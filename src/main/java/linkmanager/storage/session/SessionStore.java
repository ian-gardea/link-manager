package linkmanager.storage.session;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import linkmanager.model.Tab;
import linkmanager.platform.windows.SessionFileLock;

/** Owns one continuously locked session. Run all storage operations off the event thread. */
public final class SessionStore implements AutoCloseable {
    private final Path path;
    private final SessionFileLock file;
    private final SessionTransaction transaction;
    private final List<Tab> initial;
    private byte[] saved;

    /** Acquire before parsing. Exclusive creation is reserved for the local default. */
    public SessionStore(Path program, Path path, boolean create) throws IOException {
        this(program, path, create, boundary -> { });
    }

    /** Allow the integration harness to stop the real protocol at a deterministic boundary. */
    SessionStore(Path program, Path path, boolean create, SessionFileLock.WriteProbe probe) throws IOException {
        this.path = path;
        if (create && !path.equals(program.resolve("session.xml"))) {
            throw new IOException("Only the local default can be initialized.");
        }
        transaction = new SessionTransaction(program, path, probe);
        byte[] blank = create ? DefaultSession.contents() : null;
        if (create) {
            decode(blank);
        }
        file = transaction.acquire(blank);
        try {
            saved = file.read();
            initial = decode(saved);
        } catch (IOException | RuntimeException | Error failure) {
            try {
                close();
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    private List<Tab> decode(byte[] bytes) throws IOException {
        if (bytes.length == 0 || bytes[0] == 0) {
            throw new IOException(path + ": empty or incomplete session. Restore the original ledger or open a verified copy.");
        }
        try {
            return SessionReader.read(new ByteArrayInputStream(bytes));
        } catch (IOException failure) {
            throw new IOException("Could not read session " + path + "\n" + failure.getMessage(), failure);
        }
    }

    /** Identify an active alias without opening its contents. */
    public synchronized boolean owns(Path candidate) throws IOException {
        return file.matches(candidate);
    }

    /** Reload for a confirmed reopen of this same owned object. */
    public synchronized List<Tab> reload() throws IOException {
        transaction.reconcile(false);
        byte[] contents = file.read();
        if (!Arrays.equals(saved, contents)) {
            throw new IOException(path + ": unexpected changes to owned session.");
        }
        return decode(contents);
    }

    /** Returns the immutable opening snapshot, independent of later saves. */
    public List<Tab> initialTabs() {
        return initial;
    }

    /** Read after the save worker completes to show any deferred checkpoint warning. */
    public String warning() {
        return transaction.warning();
    }

    /** Reads a fresh copy through the owned handle for integrity checks. */
    public synchronized byte[] contents() throws IOException {
        return file.read();
    }

    /** Validate and journal before mutation. Never advance the baseline on failure. */
    public synchronized void save(List<Tab> tabs, String generation, long revision) throws IOException {
        byte[] next = SessionWriter.encode(tabs);
        if (!tabs.equals(decode(next))) {
            throw new IOException("The session could not be saved without changing its contents.");
        }
        transaction.save(saved, next, generation, revision);
        saved = next;
    }

    /** File identity used to bind the recovery envelope without another content open. */
    public String identity() {
        return file.identity();
    }

    /** Release after the final save or when abandoning a candidate. */
    @Override
    public synchronized void close() throws IOException {
        file.close();
    }
}
