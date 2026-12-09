package linkmanager;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import linkmanager.application.session.SessionStartup;
import linkmanager.model.Tab;
import linkmanager.storage.session.SessionReader;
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
            List<Tab> tabs = SessionReader.read(session);
            SwingUtilities.invokeLater(() -> new MainWindow(session, tabs).setVisible(true));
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
