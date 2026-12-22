package linkmanager.storage.settings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Locale;
import linkmanager.application.port.WindowLayout;
import linkmanager.storage.ledger.RecoveryLedger;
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
        Map<String, String> patch = new LinkedHashMap<>();
        patch.put("startup", selected.equals(program.resolve("session.xml")) ? "default" : selected.toString());
        update(program, "session", patch, java.util.Collections.emptyMap());
    }

    private static List<String> readLines(Path ini) throws IOException {
        try {
            return Files.readAllLines(ini, StandardCharsets.UTF_8);
        } catch (NoSuchFileException missing) {
            return new java.util.ArrayList<>();
        }
    }

    public static WindowLayout layout(Path program) throws IOException {
        Map<String, String> values = new LinkedHashMap<>();
        Map<String, String> window = new LinkedHashMap<>();
        Map<String, String> active = null;
        for (String raw : readLines(program.resolve("link-manager.ini"))) {
            String line = raw.trim();
            int separator = line.indexOf('=');
            if (line.startsWith("[") && line.endsWith("]")) {
                String group = line.substring(1, line.length() - 1).trim();
                active = "window".equalsIgnoreCase(group) ? window : "columns".equalsIgnoreCase(group) ? values : null;
            } else if (active != null && separator > 0) {
                active.put(line.substring(0, separator).trim().toLowerCase(Locale.ROOT),
                        line.substring(separator + 1).trim());
            }
        }
        return new WindowLayout(!"false".equalsIgnoreCase(values.get("showtype")),
                !"false".equalsIgnoreCase(values.get("showtarget")),
                width(values.get("namewidth"), 130, WindowLayout.DEFAULT.nameWidth),
                width(values.get("typewidth"), 65, WindowLayout.DEFAULT.typeWidth),
                coordinate(window.get("x")), coordinate(window.get("y")),
                width(window.get("width"), 1, 0), width(window.get("height"), 1, 0),
                width(window.get("divider"), 0, -1), Boolean.parseBoolean(window.get("maximized")));
    }

    private static int coordinate(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException missing) {
            return Integer.MIN_VALUE;
        }
    }

    private static int width(String value, int minimum, int fallback) {
        try {
            int pixels = Integer.parseInt(value);
            return pixels >= minimum && pixels <= 65535 ? pixels : fallback;
        } catch (NumberFormatException invalid) {
            return fallback;
        }
    }

    public static void saveLayout(Path program, WindowLayout before, WindowLayout after) throws IOException {
        Map<String, String> patch = new LinkedHashMap<>();
        if (before.showType != after.showType) patch.put("showtype", Boolean.toString(after.showType));
        if (before.showTarget != after.showTarget) patch.put("showtarget", Boolean.toString(after.showTarget));
        if (before.nameWidth != after.nameWidth) patch.put("namewidth", Integer.toString(after.nameWidth));
        if (before.typeWidth != after.typeWidth) patch.put("typewidth", Integer.toString(after.typeWidth));
        Map<String, String> window = new LinkedHashMap<>();
        if (before.x != after.x || before.y != after.y || before.width != after.width || before.height != after.height) {
            window.put("x", Integer.toString(after.x));
            window.put("y", Integer.toString(after.y));
            window.put("width", Integer.toString(after.width));
            window.put("height", Integer.toString(after.height));
        }
        if (before.divider != after.divider) window.put("divider", Integer.toString(after.divider));
        if (before.maximized != after.maximized) window.put("maximized", Boolean.toString(after.maximized));
        if (!patch.isEmpty() || !window.isEmpty()) {
            new RecoveryLedger(program).updateSettings(dir -> update(dir, "columns", patch, window));
        }
    }

    private static void update(Path program, String group, Map<String, String> patch,
            Map<String, String> window) throws IOException {
        Path ini = program.resolve("link-manager.ini");
        List<String> lines = readLines(ini);
        if (!patch.isEmpty()) merge(ini, lines, group, patch);
        if (!window.isEmpty()) merge(ini, lines, "window", window);
        publish(program, ini, lines);
    }

    private static void merge(Path ini, List<String> lines, String group, Map<String, String> patch) throws IOException {
        int section = -1;
        Map<String, Integer> keys = new LinkedHashMap<>();
        boolean active = false;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.startsWith("[") && line.endsWith("]")) {
                active = group.equalsIgnoreCase(line.substring(1, line.length() - 1).trim());
                if (active) {
                    section = i;
                }
            } else if (active && line.indexOf('=') > 0) {
                String key = line.substring(0, line.indexOf('=')).trim().toLowerCase(Locale.ROOT);
                if (patch.containsKey(key) && keys.put(key, i) != null) {
                    throw new IOException("Repair duplicate " + key + " settings in " + ini);
                }
            }
        }
        if (section < 0) {
            section = lines.size();
            lines.add("[" + group + "]");
        }
        List<String> additions = new java.util.ArrayList<>();
        for (Map.Entry<String, String> entry : patch.entrySet()) {
            Integer existing = keys.get(entry.getKey());
            String value = entry.getKey() + "=" + entry.getValue();
            if (existing == null) additions.add(value);
            else lines.set(existing, value);
        }
        lines.addAll(section + 1, additions);
    }

    private static void publish(Path program, Path ini, List<String> lines) throws IOException {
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
