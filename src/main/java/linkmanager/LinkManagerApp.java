package linkmanager;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import linkmanager.application.session.SessionManager;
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
            SessionManager manager = SessionServices.start(program,
                    new SessionPrompts(null, null, SessionDialogs.bind(null)));
            if (manager != null) {
                try {
                    SessionPrompts.onSwing(() -> {
                        new MainWindow(manager, SessionDialogs::bind, new linkmanager.platform.windows.WindowsTargetLauncher()).setVisible(true);
                        return null;
                    });
                } catch (RuntimeException failure) {
                    manager.close();
                    throw failure;
                }
            }
        } catch (IOException | URISyntaxException | RuntimeException failure) {
            SessionPrompts.startupError(failure.getMessage());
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
