package linkmanager.application.port;

import java.io.IOException;
import java.nio.file.Path;

/** A picker bound to its window by the UI. Call on a worker, returning null on cancel. */
@FunctionalInterface
public interface FileDialogs {
    Path choose(boolean save, String title, Path directory) throws IOException;
}
