package linkmanager.storage.settings;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import linkmanager.application.port.Diagnostics;
import linkmanager.application.port.LogSettings;
import linkmanager.application.port.LogSettings.Level;
import static java.nio.file.StandardOpenOption.*;

/** One serialized sink per running application. Configuration changes and close follow queued events. */
public final class DiagnosticLog implements Diagnostics, AutoCloseable {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private final Path folder;
    private final Consumer<String> warning;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile LogSettings settings;
    /** Only the logging worker mutates the active channel and rotation state. */
    private FileChannel output;
    private boolean suspended;
    private int sequence;

    /** Configure the portable log destination and a separate warning channel for sink failures. */
    public DiagnosticLog(Path program, LogSettings initial, Consumer<String> warning) {
        folder = program.resolve("logs");
        settings = initial;
        this.warning = warning;
    }

    /** Applying even unchanged settings retries a suspended sink. */
    public synchronized void configure(LogSettings next) {
        LogSettings previous = settings;
        settings = next;
        worker.execute(() -> {
            if (suspended || next.level == Level.OFF || previous.files != next.files || previous.sizeMB != next.sizeMB) {
                suspended = false;
                release();
            }
        });
    }

    /** Capture event time and filtering settings at submission. The worker handles formatting and disk access. */
    @Override public synchronized void log(Level level, String component, String event, Throwable failure) {
        LogSettings config = settings;
        if (worker.isShutdown() || level == Level.OFF || level.ordinal() > config.level.ordinal()) return;
        LocalDateTime time = LocalDateTime.now();
        worker.execute(() -> {
            if (suspended) return;
            try {
                String prefix = STAMP.format(time) + " [" + level + "] " + component + " - ";
                StringBuilder text = new StringBuilder(event);
                // Exception messages can contain target data. Retain the category and optional stack frames only.
                if (failure != null) {
                    text.append(" category=").append(failure.getClass().getSimpleName());
                    if (config.level == Level.DEBUG) {
                        for (StackTraceElement frame : failure.getStackTrace()) text.append("\n    at ").append(frame);
                    }
                }
                for (String line : text.toString().split("\\R")) {
                    byte[] bytes = (prefix + line + "\r\n").getBytes(StandardCharsets.UTF_8);
                    if (output == null || output.size() + bytes.length > config.sizeMB * 1048576L) rotate(config.files);
                    ByteBuffer buffer = ByteBuffer.wrap(bytes);
                    while (buffer.hasRemaining()) output.write(buffer);
                }
            } catch (IOException | RuntimeException failed) {
                release();
                suspend();
            }
        });
    }

    /** Pause output after a sink failure and report the problem outside the failed log. */
    private void suspend() {
        if (!suspended) {
            suspended = true;
            warning.accept("Logging paused. Check the logs folder and free space, then click Apply in Settings to retry.");
        }
    }

    /** Release the active channel before rotation or shutdown. */
    private void release() {
        try {
            if (output != null) output.close();
        } catch (IOException failure) {
            suspend();
        } finally {
            output = null;
        }
    }

    /** Serialize creation and cleanup across processes, including the gap before acquiring a file lock. */
    private void rotate(int limit) throws IOException {
        release();
        Files.createDirectories(folder);
        if (Files.isSymbolicLink(folder)) throw new IOException("Unexpected log directory link");
        synchronized (DiagnosticLog.class) {
            try (FileChannel gate = FileChannel.open(folder.resolve(".rotation.lock"), CREATE, WRITE);
                    FileLock ignored = gate.lock()) {
                String pid = java.lang.management.ManagementFactory.getRuntimeMXBean().getName().split("@")[0];
                String base = "link-manager-" + NAME.format(LocalDateTime.now()) + "-" + pid;
                while (true) {
                    String suffix = sequence == 0 ? "" : "-" + sequence;
                    sequence++;
                    try {
                        output = FileChannel.open(folder.resolve(base + suffix + ".log"), CREATE_NEW, WRITE);
                        break;
                    } catch (FileAlreadyExistsException collision) {
                        // Another run may have reused this process ID.
                    }
                }
                output.lock();
                prune(limit);
            }
        }
    }

    /** Enforce the retention limit while protecting files held by other instances. */
    private void prune(int limit) throws IOException {
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(folder, "link-manager-*.log")) {
            for (Path file : entries) {
                if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                        && file.getFileName().toString().matches("link-manager-[0-9]{8}-[0-9]{6}-[0-9]+(-[0-9]+)?\\.log"))
                    files.add(file);
            }
        }
        files.sort(Comparator.comparingLong(file -> file.toFile().lastModified()));
        int count = files.size();
        for (Path file : files) {
            if (count <= limit) break;
            try (FileChannel candidate = FileChannel.open(file, WRITE);
                    FileLock lock = candidate.tryLock()) {
                if (lock == null) continue;
            } catch (OverlappingFileLockException | IOException active) {
                continue;
            }
            if (Files.deleteIfExists(file)) count--;
        }
    }

    /** Drain accepted events without blocking the Swing thread. */
    @Override public synchronized void close() {
        if (worker.isShutdown()) return;
        worker.execute(this::release);
        worker.shutdown();
    }

    /** Let integration checks wait for queued disk work after shutdown. */
    boolean drained() throws InterruptedException {
        return worker.awaitTermination(10, TimeUnit.SECONDS);
    }
}
