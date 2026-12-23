package linkmanager.application.port;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import linkmanager.model.Tab;

/** Recovery leases, verified snapshots and durable retirement, invoked on workers. */
public interface RecoveryService {
    /** Exclusive lease identifying a live recovery producer across session switches. */
    interface Owner extends AutoCloseable {
        /** Return the token used to associate generations with this lease. */
        String id();
        /** Release the lease so a later process can inspect abandoned captures. */
        @Override void close() throws IOException;
    }

    /** Hold one orphan through prompts and retries. Closing without a decision leaves it eligible. */
    interface Claim extends AutoCloseable {
        /** Identify the capture that a recovery write must consume. */
        String id();
        /** Return the original source description for the recovery prompt. */
        String source();
        /** Return the publication timestamp in milliseconds since the epoch. */
        long published();
        /** Supply the validated document for a recovery destination. */
        byte[] xml();
        /** Persist an explicit refusal so the image will no longer be offered. */
        void decline() throws IOException;
        /** A successful destination commit already consumed this image. */
        void retired();
        /** Release the lease even when the prompt was cancelled without a decision. */
        @Override void close() throws IOException;
    }

    /** Establish exclusive ownership before registering an editor generation. */
    Owner acquire() throws IOException;
    /** Claim an eligible abandoned image, or return null when none is available. */
    Claim claimNext() throws IOException;
    /** Bind an editor lifetime to its file identity, original bytes and decoded content. */
    void register(String owner, String generation, Path source, String identity,
            byte[] baseline, List<Tab> tabs) throws IOException;
    /** Encode and verify a complete snapshot before entering the publication transaction. */
    byte[] stage(List<Tab> tabs) throws IOException;
    /** Publish a staged image subject to the generation's saved and observed revisions. */
    void publish(String generation, long revision, byte[] image) throws IOException;
    /** Retire the generation and optionally record the next startup path in the same decision. */
    void discard(String generation, Path next) throws IOException;
    /** Replay the latest committed startup selection, optionally recording a new choice. */
    void materialize(Path selection) throws IOException;
}
