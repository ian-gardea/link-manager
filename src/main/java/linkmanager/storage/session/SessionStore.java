package linkmanager.storage.session;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import linkmanager.application.port.SessionStorage;
import linkmanager.model.Tab;
import linkmanager.platform.windows.SessionFileLock;
import linkmanager.storage.xml.DefaultSessionFactory;
import linkmanager.storage.xml.LegacySessionV1;
import linkmanager.storage.xml.SessionReader;
import linkmanager.storage.xml.SessionWriter;

/** Owns one continuously locked session. Run all storage operations off the event thread. */
public final class SessionStore implements SessionStorage.Session {
    private final Path path;
    private final SessionFileLock file;
    private final SessionTransaction transaction;
    private List<Tab> initial;
    private byte[] saved;

    /** Acquire before parsing. Exclusive creation is reserved for the local default. */
    public SessionStore(Path program, Path path, boolean create) throws IOException {
        this(program, path, create, boundary -> { });
    }

    /** Allow the integration harness to stop the real protocol at a deterministic boundary. */
    SessionStore(Path program, Path path, boolean create, SessionFileLock.WriteProbe probe) throws IOException {
        this(program, path, create ? defaultBytes(program, path) : null, null, probe, true);
    }

    /** Serialize the initial model before attempting exclusive creation. */
    private static byte[] defaultBytes(Path program, Path path) throws IOException {
        if (!path.equals(program.resolve("session.xml"))) {
            throw new IOException("Only the local default can be initialized.");
        }
        return DefaultSessionFactory.contents();
    }

    /** Own and reconcile without parsing the configured document before recovery. */
    public static SessionStore reserve(Path program, Path path) throws IOException {
        return new SessionStore(program, path, null, null, point -> { }, false);
    }

    SessionStore(Path program, Path path, byte[] blank, String operation,
            SessionFileLock.WriteProbe probe, boolean load) throws IOException {
        this.path = path;
        transaction = new SessionTransaction(program, path, probe);
        List<Tab> validated = blank == null ? null : decode(blank);
        file = operation == null ? transaction.acquire(blank) : transaction.acquire(blank, operation);
        try {
            if (operation != null && blank != null) {
                saved = blank;
                initial = validated;
            } else if (load) {
                load();
            }
        } catch (IOException | RuntimeException | Error failure) {
            try {
                close();
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    /** Initialize the store from its owned file and retain the baseline for subsequent saves. */
    private void load() throws IOException {
        saved = file.read();
        initial = decode(saved);
    }

    /** Classify only after the recovery decision. Null means the version 2 editor is ready. */
    public LegacySessionV1 inspect() throws IOException {
        saved = file.read();
        if (saved.length == 0 || saved[0] == 0) {
            throw new IOException("Empty or incomplete session. Open a verified saved copy.");
        }
        return SessionReader.inspect(new ByteArrayInputStream(saved), tabs -> initial = tabs);
    }

    /** Retry the outstanding transaction without opening another content handle. */
    void reconcile() throws IOException {
        transaction.reconcile(false);
    }

    /** Caller confirmed replacement while this exact object was held. */
    void replace(Path selected, byte[] xml, String operation) throws IOException {
        List<Tab> validated = decode(xml);
        transaction.save(file.read(), xml, operation, 0, selected);
        saved = xml;
        initial = validated;
    }

    /** Translate an invalid stored document into an I/O failure at the storage boundary. */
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

    /** Standalone stores without an editor switch retain the originally reserved path. */
    public void save(List<Tab> tabs, String generation, long revision) throws IOException {
        save(tabs, generation, revision, path);
    }

    /** Validate and journal before mutation. Never advance the baseline on failure. */
    @Override
    public synchronized void save(List<Tab> tabs, String generation, long revision, Path selected) throws IOException {
        byte[] next = SessionWriter.encode(tabs);
        if (!tabs.equals(decode(next))) {
            throw new IOException("The session could not be saved without changing its contents.");
        }
        transaction.save(saved, next, generation, revision, selected);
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
