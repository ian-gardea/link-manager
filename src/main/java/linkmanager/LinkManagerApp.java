package linkmanager;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import linkmanager.storage.session.DefaultSession;
import linkmanager.ui.swing.MainWindow;

/** Starts the desktop application after preparing its program-local session file. */
public class LinkManagerApp {
    /**
     * Prepares the default session on the startup thread, then opens the window on the
     * Swing event dispatch thread. A startup failure is reported in a dialog.
     *
     * @param args command-line arguments, currently unused
     */
    public static void main(String[] args) {
        Path session = null;
        try {
            session = programDirectory().resolve("session.xml");
            DefaultSession.initialize(session);
        } catch (IOException | URISyntaxException | RuntimeException failure) {
            String location = session == null ? "the program directory" : session.toString();
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(null,
                    "Could not initialize the default session at " + location + ".\n" + failure.getMessage(),
                    "Link Manager", JOptionPane.ERROR_MESSAGE));
            return;
        }
        SwingUtilities.invokeLater(() -> new MainWindow().setVisible(true));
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
