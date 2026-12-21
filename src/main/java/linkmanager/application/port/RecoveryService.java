package linkmanager.application.port;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import linkmanager.model.Tab;

/** Recovery leases, verified snapshots and durable retirement, invoked on workers. */
public interface RecoveryService {
    interface Owner extends AutoCloseable {
        String id();
        @Override void close() throws IOException;
    }

    /** Hold one orphan through prompts and retries. Closing without a decision leaves it eligible. */
    interface Claim extends AutoCloseable {
        String id();
        String source();
        long published();
        byte[] xml();
        void decline() throws IOException;
        /** A successful destination commit already consumed this image. */
        void retired();
        @Override void close() throws IOException;
    }

    Owner acquire() throws IOException;
    Claim claimNext() throws IOException;
    void register(String owner, String generation, Path source, String identity,
            byte[] baseline, List<Tab> tabs) throws IOException;
    byte[] stage(List<Tab> tabs) throws IOException;
    void publish(String generation, long revision, byte[] image) throws IOException;
    void discard(String generation, Path next) throws IOException;
    /** Replay the latest committed startup selection, optionally recording a new choice. */
    void materialize(Path selection) throws IOException;
}
