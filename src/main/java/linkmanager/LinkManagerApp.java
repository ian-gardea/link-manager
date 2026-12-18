package linkmanager;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import linkmanager.application.session.SessionEditor;
import linkmanager.application.session.SessionStartup;
import linkmanager.storage.session.SessionStore;
import linkmanager.ui.swing.MainWindow;

/** Resolves the configured startup session before starting the Swing shell. */
public class LinkManagerApp {
    /**
     * Creates a missing session and reads it off the event dispatch thread.
     * Reports startup errors on the event dispatch thread.
     *
     * @param args command-line arguments, currently unused
     */
    public static void main(String[] args) {
        try {
            Path session = SessionStartup.prepare(programDirectory());
            SessionStore store = new SessionStore(session);
            SwingUtilities.invokeLater(() -> new MainWindow(session, new SessionEditor(store)).setVisible(true));
        } catch (IOException | URISyntaxException | RuntimeException failure) {
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(null,
                    failure.getMessage(), "Link Manager startup", JOptionPane.ERROR_MESSAGE));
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
    private static Path programDirectory() throws URISyntaxException {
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
                ? codeLocation.resolveSibling("dev-run")
                : codeLocation.getParent();
    }
}
