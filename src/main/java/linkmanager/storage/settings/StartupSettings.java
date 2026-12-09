package linkmanager.storage.settings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/** Reads the effective startup location from the program-local INI. */
public final class StartupSettings {
    private StartupSettings() {
    }

    /**
     * Resolves the default or an absolute custom session path from [session] startup.
     * A missing INI or startup key selects the local default.
     *
     * @param programDirectory absolute directory containing the INI and local default
     * @return the selected startup location
     * @throws IOException if the INI is unreadable or its startup setting is invalid
     */
    public static Path read(Path programDirectory) throws IOException {
        Path ini = programDirectory.resolve("link-manager.ini");
        List<String> lines;
        try {
            lines = Files.readAllLines(ini, StandardCharsets.UTF_8);
        } catch (NoSuchFileException missing) {
            return programDirectory.resolve("session.xml");
        }
        boolean inSession = false;
        String startup = null;
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith(";") || line.startsWith("#")) {
                continue;
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                inSession = "session".equalsIgnoreCase(line.substring(1, line.length() - 1).trim());
                continue;
            }
            int equals = line.indexOf('=');
            String key = (equals < 0 ? line : line.substring(0, equals)).trim();
            if (inSession && "startup".equalsIgnoreCase(key)) {
                if (equals < 0 || startup != null) {
                    throw new IOException(ini + ": expected exactly one startup assignment in [session].");
                }
                startup = line.substring(equals + 1).trim();
            }
        }
        if (startup == null || "default".equalsIgnoreCase(startup)) {
            return programDirectory.resolve("session.xml");
        }
        if (startup.length() >= 2 && startup.startsWith("\"") && startup.endsWith("\"")) {
            startup = startup.substring(1, startup.length() - 1);
        }
        try {
            Path selected = Paths.get(startup);
            if (startup.indexOf('"') < 0 && selected.isAbsolute()) {
                return selected;
            }
        } catch (InvalidPathException invalid) {
            throw new IOException(ini + ": invalid [session] startup path.", invalid);
        }
        throw new IOException(ini + ": set [session] startup to default or an absolute path with optional matching quotes.");
    }
}
