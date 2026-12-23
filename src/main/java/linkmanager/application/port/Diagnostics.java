package linkmanager.application.port;

import linkmanager.application.port.LogSettings.Level;

/** Publish only safe event descriptions. Never forward UI text, names, paths or exception messages. */
@FunctionalInterface
public interface Diagnostics {
    Diagnostics NONE = (level, component, event, failure) -> {};
    void log(Level level, String component, String event, Throwable failure);

    default void log(Level level, String component, String event) {
        log(level, component, event, null);
    }
}
