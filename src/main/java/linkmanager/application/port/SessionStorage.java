package linkmanager.application.port;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;
import linkmanager.model.Tab;

/** Serialized session I/O. The caller owns each returned session until transfer or close. */
public interface SessionStorage {
    /** Validated legacy input. Conversion only runs after user consent. */
    @FunctionalInterface
    interface Legacy {
        /** Convert the validated source and append descriptions of omitted entries to the caller's list. */
        byte[] convert(List<String> skipped) throws IOException;
    }

    /** Return tokens only to their originating storage adapter. Save retains the same handle and reports durable failures. */
    interface Session extends AutoCloseable {
        /** Return legacy input or populate initialTabs for a current session. */
        Legacy inspect() throws IOException;
        /** Compare the file behind the path with the held object, including filesystem aliases. */
        boolean owns(Path path) throws IOException;
        /** Read and validate the session again through the existing reservation. */
        List<Tab> reload() throws IOException;
        /** Return the model populated by opening or inspecting a current document. */
        List<Tab> initialTabs();
        /** Supply the source bytes used to establish the recovery baseline. */
        byte[] contents() throws IOException;
        /** Identify the owned file independently of the name used to open it. */
        String identity();
        /** Return any deferred cleanup warning associated with the operation. */
        String warning();
        /**
         * Verify the active name still identifies the held file, commit a revision and advance its recovery baseline together. Propagate persistence failures as IOException.
         */
        void save(List<Tab> tabs, String generation, long revision, Path selected) throws IOException;
        /** Release the session reservation when ownership ends. */
        @Override void close() throws IOException;
    }

    /** Reserve without decoding so startup can reconcile recovery first. */
    Session reserve(Path path) throws IOException;
    /** Acquire and decode an existing session or exclusively create the default. */
    Session open(Path path, boolean create) throws IOException;
    /** Resolve outstanding writes associated with the claim before offering recovery. */
    void reconcile(Session source, String capture) throws IOException;
    /** Commit a conversion or recovery. Null means the overwrite was declined. */
    Session write(Session source, Path path, byte[] xml, String capture, Predicate<Path> overwrite) throws IOException;
    /** Commit a replacement and exchange recovery generations together. Null leaves the old session active. */
    Session switchTo(Session active, Path path, byte[] xml, String oldId, String nextId,
            Predicate<Path> overwrite, Predicate<Path> replaceActive) throws IOException;
}
