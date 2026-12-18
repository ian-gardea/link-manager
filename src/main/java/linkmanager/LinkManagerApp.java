package linkmanager;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.awt.FileDialog;
import java.awt.Frame;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import linkmanager.application.session.SessionManager;
import linkmanager.application.session.SessionStartup;
import linkmanager.ui.swing.MainWindow;

/** Resolves the configured startup session before starting the Swing shell. */
public class LinkManagerApp {
    /** Transfer ownership to Swing after successful construction. */
    public static void main(String[] args) {
        try {
            Path program = programDirectory();
            System.setProperty("jna.tmpdir", program.toString());
            System.setProperty("org.sqlite.tmpdir", program.toString());
            SessionManager manager = SessionStartup.start(program, new Dialogs());
            if (manager != null) {
                try {
                    onSwing(() -> {
                        new MainWindow(manager).setVisible(true);
                        return null;
                    });
                } catch (RuntimeException failure) {
                    manager.close();
                    throw failure;
                }
            }
        } catch (IOException | URISyntaxException | RuntimeException failure) {
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(null,
                    failure.getMessage(), "Link Manager startup", JOptionPane.ERROR_MESSAGE));
        }
    }

    /** Only the main thread waits for modal answers. */
    private static <T> T onSwing(Callable<T> question) {
        FutureTask<T> task = new FutureTask<>(question);
        SwingUtilities.invokeLater(task);
        try {
            return task.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        } catch (java.util.concurrent.ExecutionException failure) {
            throw new IllegalStateException(failure.getCause());
        }
    }

    /** Native file picker and startup choices. */
    private static final class Dialogs implements SessionStartup.Prompts {
        public int missingDefault(Path path) {
            return onSwing(() -> JOptionPane.showOptionDialog(null, "No default session at " + path,
                    "Link Manager", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null,
                    new String[]{"Create", "Import", "Cancel"}, "Create"));
        }

        public boolean openExisting(String error) {
            return onSwing(() -> JOptionPane.showOptionDialog(null, error, "Link Manager startup",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.ERROR_MESSAGE, null,
                    new String[]{"Open Existing File", "Cancel"}, "Open Existing File") == 0);
        }

        public Path choose() {
            return onSwing(() -> {
                FileDialog dialog = new FileDialog((Frame) null, "Open Existing File", FileDialog.LOAD);
                try {
                    dialog.setVisible(true);
                    return dialog.getFile() == null ? null : Paths.get(dialog.getDirectory(), dialog.getFile());
                } finally {
                    dialog.dispose();
                }
            });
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
