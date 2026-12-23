package linkmanager;

import java.io.IOException;
import linkmanager.application.port.LogSettings;
import linkmanager.application.port.Appearance;
import linkmanager.ui.swing.AppearanceStyle;
import linkmanager.storage.settings.DiagnosticLog;
import static linkmanager.application.port.LogSettings.Level.*;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import linkmanager.application.session.SessionManager;
import linkmanager.application.port.WindowLayout;
import linkmanager.storage.settings.StartupSettings;
import linkmanager.platform.windows.SessionDialogs;
import linkmanager.ui.swing.MainWindow;
import linkmanager.ui.swing.SessionPrompts;

/** Resolves the configured startup session before starting the Swing shell. */
public class LinkManagerApp {
    /** Transfer ownership to Swing after successful construction. */
    public static void main(String[] args) {
        try {
            Path program = programDirectory();
            System.setProperty("jna.tmpdir", program.toString());
            System.setProperty("org.sqlite.tmpdir", program.toString());
            start(program);
        } catch (IOException | URISyntaxException | RuntimeException failure) {
            SessionPrompts.startupError(failure.getMessage());
        }
    }

    /** Load portable preferences, run startup selection and hand the owned session to Swing. */
    private static void start(Path program) throws IOException {
        java.util.List<String> warnings = new java.util.ArrayList<>();
        Appearance appearance = Appearance.DEFAULT;
        LogSettings settings = LogSettings.DEFAULT;
        try {
            StartupSettings.installDefaults(program);
            appearance = StartupSettings.appearance(program, warnings::add);
            settings = StartupSettings.diagnostics(program, warnings::add);
        } catch (IOException failure) {
            warnings.add("Could not load preferences. Check link-manager.ini and directory permissions.");
        }
        Appearance style = appearance;
        // Install the theme before creating any startup prompts or window components.
        SessionPrompts.onSwing(() -> {
            AppearanceStyle.install(style);
            return null;
        });
        LogSettings initial = settings;
        MainWindow[] active = new MainWindow[1];
        DiagnosticLog log = new DiagnosticLog(program, initial, message ->
                javax.swing.SwingUtilities.invokeLater(() -> {
                    // Buffer early warnings until the notification pane exists.
                    if (active[0] == null) warnings.add(message);
                    else active[0].notifyUser(message);
                }));
        boolean repair = !warnings.isEmpty();
        try {
            log.log(INFO, "Application", "Starting Link Manager 2.0");
            if (repair) log.log(WARN, "Settings", "Using fallback preferences");
            log.log(DEBUG, "Startup", "Checking session ownership, recovery and validation");
            SessionManager manager = SessionServices.start(program,
                    new SessionPrompts(null, null, SessionDialogs.bind(null), log));
            if (manager != null) {
                log.log(INFO, "Startup", "Session opened");
                try {
                    WindowLayout layout = readLayout(program);
                    SessionPrompts.onSwing(() -> {
                        MainWindow window = new MainWindow(manager, SessionDialogs::bind,
                                new linkmanager.platform.windows.WindowsTargetLauncher(), layout,
                                (before, after) -> StartupSettings.saveLayout(program, before, after), log);
                        window.enableSettings(initial, style, repair,
                                (old, next, from, to, prior, chosen) ->
                                        StartupSettings.savePreferences(program, old, next, from, to, prior, chosen),
                                log::configure, program.resolve("logs"));
                        window.addWindowListener(new java.awt.event.WindowAdapter() {
                            @Override public void windowClosed(java.awt.event.WindowEvent event) {
                                log.log(INFO, "Application", "Shutdown");
                                log.close();
                            }
                        });
                        active[0] = window;
                        warnings.forEach(window::notifyUser);
                        window.setVisible(true);
                        return null;
                    });
                } catch (RuntimeException failure) {
                    manager.close();
                    throw failure;
                }
            } else {
                log.close();
            }
        } catch (IOException | RuntimeException failure) {
            log.log(ERROR, "Startup", "Startup failed", failure);
            log.close();
            throw failure;
        }
    }

    /** Read window placement independently so a bad layout cannot prevent startup. */
    private static WindowLayout readLayout(Path program) {
        try {
            return StartupSettings.layout(program);
        } catch (IOException failure) {
            System.err.println("Could not read layout preferences: " + failure.getMessage());
            return WindowLayout.DEFAULT;
        }
    }

    /**
     * Resolves the program directory independently of the working directory.
     *
     * @return the absolute launcher override, the JAR's parent, or a sibling
     *         {@code dev-run} directory when running from compiled classes
     * @throws URISyntaxException if the application code location is not a valid URI
     * @throws IllegalArgumentException if the launcher override is relative
     */
    private static Path programDirectory() throws URISyntaxException, IOException {
        String configuredDirectory = System.getProperty("linkmanager.programDir");
        if (configuredDirectory != null) {
            Path directory = Paths.get(configuredDirectory);
            if (!directory.isAbsolute()) {
                throw new IllegalArgumentException("linkmanager.programDir must be an absolute path.");
            }
            return directory;
        }

        Path codeLocation = Paths.get(LinkManagerApp.class.getProtectionDomain()
                .getCodeSource().getLocation().toURI());
        // Maven and VS Code launch compiled classes from target/classes.
        return Files.isDirectory(codeLocation)
                ? Files.createDirectories(codeLocation.resolveSibling("dev-run"))
                : codeLocation.getParent();
    }
}
