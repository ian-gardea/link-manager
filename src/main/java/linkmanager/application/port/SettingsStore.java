package linkmanager.application.port;

import java.io.IOException;
import java.nio.file.Path;

/** Read the effective custom path, or null for the portable default. Writes are transaction effects. */
@FunctionalInterface
public interface SettingsStore {
    Path customPath() throws IOException;
}
