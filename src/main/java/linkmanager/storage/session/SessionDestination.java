package linkmanager.storage.session;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.Predicate;
import linkmanager.platform.windows.SessionFileLock;
import linkmanager.storage.ledger.RecoveryLedger;
import linkmanager.storage.ledger.SaveLedger;

/** Reserves an existing or new Save As target, retaining ownership through confirmation and commit. */
public final class SessionDestination {
    private final Path program;
    private final SessionFileLock.WriteProbe probe;

    public SessionDestination(Path program) {
        this(program, point -> { });
    }

    /** Deterministic interruption seam for the Windows integration harness. */
    SessionDestination(Path program, SessionFileLock.WriteProbe probe) {
        this.program = program;
        this.probe = probe;
    }

    /** Resolve any earlier undecided destination while its recovery lease is held. */
    public void reconcile(SessionStore configured, String capture) throws IOException {
        RecoveryLedger ledger = new RecoveryLedger(program);
        Path pending = ledger.pendingDestination(capture);
        if (pending == null) {
            return;
        }
        if (configured.owns(pending)) {
            configured.reconcile();
        } else {
            try (SessionStore ignored = SessionStore.reserve(program, pending)) {
                // Acquiring the destination performs verified rollback or checkpoint.
            } catch (SessionTransaction.Removed | NoSuchFileException absent) {
                // A new destination may have been reconciled back to absence.
            }
        }
        if (ledger.pendingDestination(capture) != null) {
            throw new IOException("Cannot resolve interrupted Save As at " + pending);
        }
    }

    /**
     * A null capture denotes conversion and requires a separate destination. A null result
     * means replacement was declined. Otherwise the caller owns the returned store.
     */
    public SessionStore write(SessionStore source, Path selected, byte[] xml, String capture,
            Predicate<Path> overwrite) throws IOException {
        String operation = capture == null ? SaveLedger.CONVERT + UUID.randomUUID() : SaveLedger.RECOVER + capture;
        return write(source, selected, xml, operation, capture != null, overwrite, overwrite);
    }

    /** Commit New or converted XML and exchange recovery generations in the same decision.
     * Null XML requests a fresh Default tab. The caller retains the active handle on cancellation. */
    public SessionStore switchTo(SessionStore active, Path selected, byte[] xml, String oldId, String nextId,
            Predicate<Path> overwrite, Predicate<Path> replaceActive) throws IOException {
        if (xml == null) {
            xml = SessionWriter.encode(SessionReader.read(new java.io.ByteArrayInputStream(DefaultSessionFactory.contents())));
        }
        return write(active, selected, xml, SaveLedger.SWITCH + oldId + "/" + nextId,
                true, overwrite, replaceActive);
    }

    private SessionStore write(SessionStore source, Path selected, byte[] xml, String operation,
            boolean allowSource, Predicate<Path> overwrite, Predicate<Path> replaceActive) throws IOException {
        if (!selected.isAbsolute() || selected.getFileName() == null) {
            throw new IOException("Choose an absolute session file path.");
        }
        Path ini = program.resolve("link-manager.ini");
        Path database = program.resolve("link-manager-transactions.db");
        if (selected.normalize().equals(ini.normalize()) || selected.normalize().equals(database.normalize())) {
            throw new IOException("Choose a session destination outside the program settings and ledger.");
        }
        if (selected.getFileName().toString()
                .matches("(?i)(link-manager-transactions[.]db-.*|recovery-.*[.]lease|save-.*[.]pending|rollback-.*[.]prepared)")
                && Files.isSameFile(program, selected.getParent())) {
            throw new IOException("Choose a different filename. This name is reserved for application data.");
        }
        if (source.owns(selected)) {
            if (!allowSource) {
                throw new IOException("Choose a separate file to preserve the legacy session.");
            }
            if (!replaceActive.test(selected)) {
                return null;
            }
            source.replace(selected, xml, operation);
            return source;
        }
        SessionStore target;
        try {
            target = new SessionStore(program, selected, null, null, probe, false);
        } catch (NoSuchFileException missing) {
            if (!selected.toString().equalsIgnoreCase(missing.getFile())
                    || !Files.isDirectory(selected.getParent())) {
                throw missing;
            }
            try {
                return new SessionStore(program, selected, xml, operation, probe, true);
            } catch (FileAlreadyExistsException appeared) {
                target = new SessionStore(program, selected, null, null, probe, false);
            }
        }
        boolean transfer = false;
        try {
            if (target.owns(ini) || target.owns(database)) {
                throw new IOException("The destination identifies a program data file.");
            }
            if (!overwrite.test(selected)) {
                return null;
            }
            target.replace(selected, xml, operation);
            transfer = true;
            return target;
        } finally {
            if (!transfer) {
                target.close();
            }
        }
    }
}
