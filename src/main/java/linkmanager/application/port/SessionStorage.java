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
        byte[] convert(List<String> skipped) throws IOException;
    }

    /** Return tokens only to their originating storage adapter. Save retains the same handle and reports durable failures. */
    interface Session extends AutoCloseable {
        /** Return legacy input or populate initialTabs for a current session. */
        Legacy inspect() throws IOException;
        boolean owns(Path path) throws IOException;
        List<Tab> reload() throws IOException;
        List<Tab> initialTabs();
        byte[] contents() throws IOException;
        String identity();
        String warning();
        void save(List<Tab> tabs, String generation, long revision) throws IOException;
        @Override void close() throws IOException;
    }

    /** Reserve without decoding so startup can reconcile recovery first. */
    Session reserve(Path path) throws IOException;
    /** Acquire and decode an existing session or exclusively create the default. */
    Session open(Path path, boolean create) throws IOException;
    void reconcile(Session source, String capture) throws IOException;
    /** Commit a conversion or recovery. Null means the overwrite was declined. */
    Session write(Session source, Path path, byte[] xml, String capture, Predicate<Path> overwrite) throws IOException;
    /** Commit a replacement and exchange recovery generations together. Null leaves the old session active. */
    Session switchTo(Session active, Path path, byte[] xml, String oldId, String nextId,
            Predicate<Path> overwrite, Predicate<Path> replaceActive) throws IOException;
}
