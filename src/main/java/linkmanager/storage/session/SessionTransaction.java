package linkmanager.storage.session;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import linkmanager.platform.windows.SessionFileLock;
import linkmanager.platform.windows.SessionFileLock.WriteProbe;
import linkmanager.storage.ledger.SaveLedger;
import linkmanager.storage.ledger.SaveLedger.Entry;
import linkmanager.storage.ledger.SaveLedger.State;

/** Serializes the external XML write with durable program-local decisions under one Windows owner. */
final class SessionTransaction {
    private final SaveLedger ledger;
    private final Path program;
    private final Path path;
    private final WriteProbe probe;
    private SessionFileLock file;
    private Path guard;
    private String pending;
    private String warning;

    /** A checkpoint may need retry even though the user's save committed. */
    String warning() {
        return warning;
    }

    SessionTransaction(Path program, Path path, WriteProbe probe) {
        this.program = program;
        this.path = path;
        this.probe = probe;
        ledger = new SaveLedger(program, path);
    }

    /** Record prior absence before CREATE_NEW. Never delete an object with uncertain provenance. */
    SessionFileLock acquire(byte[] blank) throws IOException {
        return acquire(blank, java.util.UUID.randomUUID().toString());
    }

    /** A new recovery or conversion uses its own intent, never a previous destination's payload. */
    SessionFileLock acquire(byte[] blank, String operation) throws IOException {
        Entry previous = ledger.find(null);
        Entry intent = null;
        if (blank != null) {
            if (previous != null && previous.state != State.INTENT) {
                throw problem("Outstanding default creation or save. Preserve the transaction ledger.");
            }
            // Retry an interrupted intent only with CREATE_NEW, never by adopting an existing file.
            if (previous != null && (previous.destination() || operation.startsWith(SaveLedger.RECOVER)
                    || operation.startsWith(SaveLedger.SWITCH) || operation.startsWith(SaveLedger.CONVERT))) {
                throw problem("Reconcile the previous creation before selecting this destination.");
            }
            intent = previous == null ? ledger.begin(null, null, blank, operation, 0) : previous;
            probe.at("intent");
        }
        try {
            file = new SessionFileLock(path, blank != null,
                    blank != null || (previous != null && previous.creation()));
        } catch (FileAlreadyExistsException appeared) {
            if (intent != null && previous == null) {
                ledger.forget(intent);
            }
            throw appeared;
        } catch (NoSuchFileException absent) {
            if (previous != null && previous.creation() && (previous.state == State.ABORTED
                    || (previous.state == State.INTENT && previous.destination()))) {
                ledger.forget(previous);
            } else if (previous != null && previous.state != State.INTENT) {
                throw problem("Missing file with an outstanding transaction. Preserve the ledger.");
            }
            throw absent;
        }
        try {
            guard = program.resolve("save-" + file.identity() + ".pending");
            if (intent == null) {
                reconcile(true);
                // Consume only outstanding Phase 1 journals, before parsing the session.
                new RollbackJournal(program, file).reconcile();
            } else {
                probe.at("created");
                Entry prepared = ledger.transition(intent, file.identity(), State.PREPARED, false);
                write(prepared);
            }
            return file;
        } catch (IOException | RuntimeException | Error failure) {
            try {
                file.close();
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    /** Caller validated the proposed document. Confirm the prior baseline immediately before staging. */
    void save(byte[] prior, byte[] next, String generation, long revision) throws IOException {
        save(prior, next, generation, revision, path);
    }

    /** A selected alias can share the held handle while retaining its own startup spelling. */
    void save(byte[] prior, byte[] next, String generation, long revision, Path selected) throws IOException {
        reconcile(false);
        warning = null;
        if (!Arrays.equals(prior, file.read())) {
            throw problem("Session changed. Close and reopen before editing.");
        }
        probe.at("stage");
        if (!file.matches(selected)) {
            throw problem("The selected destination changed. Select it again.");
        }
        write(new SaveLedger(program, selected).begin(file.identity(), prior, next, generation, revision));
    }

    /** The guard detects a missing ledger. It never substitutes for the ownership handle or images. */
    private void write(Entry prepared) throws IOException {
        pending = prepared.id;
        try {
            // 1. Bind this handle's identity to the durable transaction before touching session bytes.
            Files.write(guard, prepared.id.getBytes(StandardCharsets.US_ASCII),
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, StandardOpenOption.SYNC);
            Entry persisted = checked();
            if (persisted == null || persisted.state != State.PREPARED) {
                throw problem("Cannot verify prepared transaction.");
            }
            probe.at("prepared");
            // 2. Verify the complete image and recheck the selected name before committing Save As.
            file.writeVerified(persisted.after, probe);
            probe.at("before-commit");
            if (persisted.destination() && !file.matches("default".equals(persisted.path)
                    ? program.resolve("session.xml") : java.nio.file.Paths.get(persisted.path))) {
                throw problem("Destination changed during Save As. Select it again.");
            }
        } catch (IOException failure) {
            try {
                reconcile(false);
            } catch (IOException blocked) {
                blocked.addSuppressed(failure);
                throw new IOException(path + ": rollback unresolved. Preserve the ledger and session. "
                        + blocked.getMessage(), blocked);
            }
            throw failure;
        }

        // An uncertain SQL commit must be resolved from disk, never by unconditional rollback.
        try {
            ledger.transition(prepared, file.identity(), State.COMMITTED, false);
        } catch (IOException uncertain) {
            Entry decision = checked();
            if (decision == null || decision.state != State.COMMITTED) {
                reconcile(false);
                throw uncertain;
            }
        }
        // A checkpoint failure cannot turn a committed Save into a failed Save.
        try {
            probe.at("committed");
            reconcile(false);
        } catch (IOException deferred) {
            warning = "Save committed. Preserve the transaction ledger for cleanup on reopen. "
                    + deferred.getMessage();
        }
    }

    /** Refuse a missing, replaced or ambiguous decision, including through a hard-link alias. */
    private Entry checked() throws IOException {
        Entry entry = ledger.find(file.identity());
        String marker = null;
        try {
            marker = new String(Files.readAllBytes(guard), StandardCharsets.US_ASCII);
        } catch (NoSuchFileException absent) {
            // Preparation can be interrupted before marker creation or after terminal cleanup.
        }
        if ((marker != null && (entry == null || !marker.equals(entry.id)))
                || (pending != null && (entry == null || !pending.equals(entry.id)))) {
            throw problem("Missing or mismatched transaction. Restore the original program ledger.");
        }
        if (entry != null && !file.identity().equals(entry.identity)) {
            throw problem("Unverified creation or replacement. Preserve the file and ledger for review.");
        }
        return entry;
    }

    /** Resolve under ownership before exposing XML. Only restart rollback publishes interrupted edits. */
    void reconcile(boolean startup) throws IOException {
        Entry entry = checked();
        if (entry == null) {
            return;
        }
        byte[] actual = file.read();
        if (entry.state == State.COMMITTED) {
            if (!Arrays.equals(actual, entry.after)) {
                throw problem("Committed bytes differ. Preserve the session and ledger for repair.");
            }
        } else if (entry.creation()) {
            undoCreation(entry, actual);
            if (startup) {
                throw new Removed(path + ": interrupted creation was removed.");
            }
            return;
        } else if (entry.state == State.ABORTED) {
            if (!Arrays.equals(actual, entry.before)) {
                throw problem("Restored session changed before checkpoint.");
            }
        } else {
            if (!matchesWrite(actual, entry)) {
                throw problem("Unexpected session changes. Preserve the file and ledger for repair.");
            }
            if (entry.state == State.PREPARED) {
                entry = ledger.transition(entry, file.identity(), State.RESTORING, false);
            }
            probe.at("restoring");
            if (Arrays.equals(actual, entry.before)) {
                file.flushAndVerify(entry.before);
            } else {
                file.writeVerified(entry.before, boundary -> probe.at("rollback-" + boundary));
            }
            probe.at("restored");
            entry = ledger.transition(entry, file.identity(), State.ABORTED, startup);
        }
        // Clear the marker first. A crash in between leaves a ledger decision that can be replayed.
        Files.deleteIfExists(guard);
        ledger.forget(entry);
        pending = null;
    }

    /** A complete document must exactly match a known image. Partial writes carry a NUL. */
    private static boolean matchesWrite(byte[] actual, Entry entry) {
        if (Arrays.equals(actual, entry.before) || Arrays.equals(actual, entry.after)) {
            return true;
        }
        if (actual.length == 0 || actual[0] != 0) {
            return false;
        }
        if (entry.before.length == 0) {
            return actual.length <= entry.after.length
                    && Arrays.equals(Arrays.copyOfRange(actual, 1, actual.length),
                            Arrays.copyOfRange(entry.after, 1, actual.length));
        }
        // Restore the displaced first byte in memory so the prefix check can compare both images.
        byte[] body = actual.clone();
        body[0] = entry.before[0];
        return RollbackJournal.consistent(body, entry.before, entry.after);
    }

    /** Only a recorded new object with an exact proposed prefix is eligible for by-handle removal. */
    private void undoCreation(Entry entry, byte[] actual) throws IOException {
        byte[] expected = Arrays.copyOf(entry.after, actual.length);
        if (actual.length != 0 && actual[0] == 0) {
            expected[0] = 0;
        }
        if ((!entry.destination() && !path.equals(program.resolve("session.xml"))) || actual.length > entry.after.length
                || !Arrays.equals(actual, expected)) {
            throw problem("Cannot prove ownership of incomplete creation. Preserve the file for review.");
        }
        if (entry.state != State.ABORTED) {
            entry = ledger.transition(entry, file.identity(), State.ABORTED, false);
        }
        file.deleteCreated();
        Files.deleteIfExists(guard);
        file.close();
        ledger.forget(entry);
        pending = null;
    }

    /** The previously absent destination was restored to absence and its record checkpointed. */
    static final class Removed extends IOException {
        private static final long serialVersionUID = -6046120237369617213L;

        Removed(String reason) {
            super(reason);
        }
    }

    private IOException problem(String reason) {
        return new IOException(path + ": " + reason);
    }
}
