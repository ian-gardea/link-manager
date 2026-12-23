package linkmanager.application.port;

import java.io.IOException;
import java.nio.file.Path;

/** Read the effective custom path, or null for the portable default. Writes are transaction effects. */
@FunctionalInterface
public interface SettingsStore {
    /** Report unreadable settings as an I/O failure so startup can offer an alternative session. */
    Path customPath() throws IOException;
}
