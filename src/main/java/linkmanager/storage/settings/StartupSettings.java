package linkmanager.storage.settings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.nio.file.StandardCopyOption;
import java.nio.channels.FileChannel;
import java.nio.file.StandardOpenOption;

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
        Path custom = customPath(programDirectory);
        return custom == null ? programDirectory.resolve("session.xml") : custom;
    }

    /** Returns null only for the portable default, even when a custom path names the local file. */
    public static Path customPath(Path programDirectory) throws IOException {
        Path pending = new linkmanager.storage.ledger.RecoveryLedger(programDirectory).pendingPath();
        if (pending != null) {
            return pending.equals(programDirectory.resolve("session.xml")) ? null : pending;
        }
        Path ini = programDirectory.resolve("link-manager.ini");
        List<String> lines;
        try {
            lines = Files.readAllLines(ini, StandardCharsets.UTF_8);
        } catch (NoSuchFileException missing) {
            return null;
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
            return null;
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

    /** Publish only after successful opening. Preserve other keys and full-line comments. */
    public static void remember(Path program, Path selected) throws IOException {
        Path ini = program.resolve("link-manager.ini");
        List<String> lines;
        try {
            lines = Files.readAllLines(ini, StandardCharsets.UTF_8);
        } catch (NoSuchFileException missing) {
            lines = new java.util.ArrayList<>();
        }
        int section = -1;
        int key = -1;
        boolean active = false;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.startsWith("[") && line.endsWith("]")) {
                active = line.matches("(?i)\\[\\s*session\\s*\\]");
                if (active) {
                    section = i;
                }
            } else if (active && line.matches("(?i)startup\\s*=.*")) {
                if (key >= 0) {
                    throw new IOException("Repair duplicate startup settings in " + ini);
                }
                key = i;
            }
        }
        String value = "startup=" + (selected.equals(program.resolve("session.xml")) ? "default" : selected);
        if (key >= 0) {
            lines.set(key, value);
        } else if (section >= 0) {
            lines.add(section + 1, value);
        } else {
            lines.add("[session]");
            lines.add(value);
        }
        Path stage = Files.createTempFile(program, "settings-", ".tmp");
        try {
            Files.write(stage, lines, StandardCharsets.UTF_8);
            try (FileChannel channel = FileChannel.open(stage, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(stage, ini, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(stage);
        }
    }
}
