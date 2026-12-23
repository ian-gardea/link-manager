package linkmanager.storage.settings;

import java.io.IOException;
import linkmanager.application.launch.BatchLauncher;
import linkmanager.application.port.TargetLauncher;
import linkmanager.model.Link;
import linkmanager.model.target.WebTarget;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import linkmanager.application.port.LogSettings;
import linkmanager.application.port.LogSettings.Level;
import linkmanager.application.port.WindowLayout;

/** Run with assertions enabled. Uses only disposable program directories. */
public final class DiagnosticsCheck {
    /** Check preference fallbacks, logging thresholds and rotation in isolated directories. */
    public static void main(String[] args) throws Exception {
        Path program = Files.createTempDirectory("phase9-");
        Path ini = program.resolve("link-manager.ini");
        List<String> warnings = new ArrayList<>();
        StartupSettings.installDefaults(program);
        LogSettings original = StartupSettings.diagnostics(program, warnings::add);
        assert original.level == Level.ERROR && original.files == 5 && original.sizeMB == 5;
        assert warnings.isEmpty();
        Files.write(ini, Arrays.asList("; preserve me", "[diagnostics]", "level=bad", "level=DEBUG", "maxFiles=0",
                "maxFileSizeMB=8", "future=yes"), StandardCharsets.UTF_8);
        LogSettings fallback = StartupSettings.diagnostics(program, warnings::add);
        assert warnings.size() == 2 && fallback.files == 5 && fallback.level == Level.ERROR && fallback.sizeMB == 8;
        StartupSettings.savePreferences(program, null, new LogSettings(Level.DEBUG, 3, 7),
                WindowLayout.DEFAULT, WindowLayout.DEFAULT.withColumns(false, true, 400, 90));
        List<String> lines = Files.readAllLines(ini);
        assert lines.contains("; preserve me") && lines.contains("future=yes");
        assert !StartupSettings.layout(program).showType;
        LogSettings saved = StartupSettings.diagnostics(program, warnings::add);
        assert saved.files == 7 && saved.sizeMB == 3 && saved.level == Level.DEBUG;
        for (Level level : Level.values()) {
            Path dir = Files.createDirectory(program.resolve(level.name()));
            DiagnosticLog logger = new DiagnosticLog(dir, new LogSettings(level, 1, 5), warnings::add);
            for (Level candidate : Level.values()) {
                logger.log(candidate, "Test", "event-" + candidate + "\ncontinuation", new IOException("SECRET"));
            }
            java.util.concurrent.BlockingQueue<String> notices = new java.util.concurrent.LinkedBlockingQueue<>();
            try (BatchLauncher batch = new BatchLauncher(target -> {
                throw new TargetLauncher.NativeFailure(5, "Access denied");
            }, notices::add, Runnable::run, logger)) {
                batch.activate("test");
                batch.run(Collections.singletonList(new Link("id", "Private name",
                        new WebTarget("https://example.invalid/?SECRET"))));
                assert notices.poll(3, java.util.concurrent.TimeUnit.SECONDS).contains("Running");
                assert notices.poll(3, java.util.concurrent.TimeUnit.SECONDS).contains("Access denied");
                assert notices.poll(3, java.util.concurrent.TimeUnit.SECONDS).contains("1 failed");
            }
            logger.close();
            assert logger.drained();
            if (level == Level.OFF) {
                assert Files.notExists(dir.resolve("logs"));
                continue;
            }
            List<String> records = Files.readAllLines(logs(dir).get(0));
            assert records.stream().anyMatch(s -> s.contains("windowsError=5"));
            for (String line : records) {
                assert !line.contains("Private name");
                assert line.matches("[0-9-]{10} [0-9:.]{12} \\[.*") : line;
                assert !line.contains("SECRET");
            }
            for (Level candidate : Level.values()) {
                boolean allowed = candidate != Level.OFF && candidate.ordinal() <= level.ordinal();
                assert records.stream().anyMatch(s -> s.contains("event-" + candidate)) == allowed;
            }
            assert records.stream().anyMatch(s -> s.contains("at linkmanager.")) == (level == Level.DEBUG);
        }
        warnings.clear();
        Path blocked = Files.createFile(program.resolve("logs"));
        DiagnosticLog first = new DiagnosticLog(program, new LogSettings(Level.INFO, 1, 1), warnings::add);
        first.log(Level.ERROR, "Test", "one");
        first.log(Level.ERROR, "Test", "two");
        first.close();
        assert first.drained() && warnings.size() == 1;
        Files.delete(blocked);
        LogSettings small = new LogSettings(Level.INFO, 1, 1);
        DiagnosticLog live = new DiagnosticLog(program, small, warnings::add);
        live.log(Level.INFO, "Test", "still active");
        for (int i = 0; i < 200 && (logs(program).isEmpty() || Files.size(logs(program).get(0)) == 0); i++)
            Thread.sleep(10);
        assert logs(program).size() == 1;
        DiagnosticLog second = new DiagnosticLog(program, small, warnings::add);
        String payload = String.join("", Collections.nCopies(600000, "x"));
        second.log(Level.INFO, "Test", payload);
        second.log(Level.INFO, "Test", "rotated " + payload);
        second.close();
        assert second.drained();
        assert logs(program).size() == 2;
        live.log(Level.INFO, "Test", "survived");
        live.close();
        assert live.drained();
        assert logs(program).stream().anyMatch(path -> path.toFile().length() < 1024);
        assert warnings.size() == 1 : warnings;
        System.out.println("Passed INI, filtering, privacy, failure, rotation and active log retention");
    }

    /** Enumerate log files so retention can be checked independently of the active writer. */
    private static List<Path> logs(Path dir) throws IOException {
        if (!Files.isDirectory(dir.resolve("logs"))) return Collections.emptyList();
        try (java.util.stream.Stream<Path> stream = Files.list(dir.resolve("logs"))) {
            return stream.filter(path -> path.toString().endsWith(".log")).collect(Collectors.toList());
        }
    }
}
