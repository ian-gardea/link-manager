package linkmanager.application.port;

import java.io.IOException;

/** Immutable diagnostic preferences. Severity order defines cumulative filtering. */
public final class LogSettings {
    /** Verbosity thresholds from disabled through detailed tracing. */
    public enum Level { OFF, ERROR, WARN, INFO, DEBUG }
    public static final LogSettings DEFAULT = new LogSettings(Level.ERROR, 5, 5);
    public final Level level;
    public final int sizeMB, files;

    /** Combine the event threshold with file size in megabytes and the retention count. */
    public LogSettings(Level level, int sizeMB, int files) {
        if (sizeMB < 1 || files < 1 || level == null) throw new IllegalArgumentException();
        this.level = level;
        this.sizeMB = sizeMB;
        this.files = files;
    }

    /** Persist changed keys on a worker. A null baseline requests explicit repair. */
    public interface Writer {
        /** Write the requested changes and report persistence failures to the settings dialog. */
        void save(LogSettings before, LogSettings after, WindowLayout oldLayout, WindowLayout newLayout,
                Appearance oldStyle, Appearance newStyle) throws IOException;
    }
}
