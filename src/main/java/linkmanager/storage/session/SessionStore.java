package linkmanager.storage.session;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import linkmanager.model.Tab;

/** Owns the file and last known bytes for one open session. */
public final class SessionStore {
    private final Path path;
    private final List<Tab> initial;
    private byte[] saved;

    /** Reads a consistent opening snapshot. Call off the Swing thread. */
    public SessionStore(Path session) throws IOException {
        path = session.toRealPath();
        saved = Files.readAllBytes(path);
        initial = decode(saved);
    }

    private List<Tab> decode(byte[] bytes) throws IOException {
        try {
            return SessionReader.read(new ByteArrayInputStream(bytes));
        } catch (IOException failure) {
            throw new IOException("Could not read session " + path + "\n" + failure.getMessage(), failure);
        }
    }

    /** Returns the immutable opening snapshot, independent of later saves. */
    public List<Tab> initialTabs() {
        return initial;
    }

    /** Verifies the staged snapshot before atomic replacement. A failed save can be retried. */
    public synchronized void save(List<Tab> tabs) throws IOException {
        Path temp = Files.createTempFile(path.getParent(), "session-", ".tmp");
        try {
            SessionWriter.write(temp, tabs);
            byte[] next = Files.readAllBytes(temp);
            if (!tabs.equals(decode(next))) {
                throw new IOException("The session could not be saved without changing its contents.");
            }
            if (!Arrays.equals(saved, Files.readAllBytes(path))) {
                throw new IOException("Session changed on disk. Close and reopen before editing.");
            }
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            saved = next;
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
