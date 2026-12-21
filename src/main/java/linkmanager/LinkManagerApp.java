package linkmanager;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.util.List;
import linkmanager.platform.windows.SessionDialogs;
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
            SessionManager manager = SessionStartup.start(program, new Dialogs(null, null));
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
    public static final class Dialogs implements SessionStartup.Prompts {
        private final java.awt.Window parent;
        private final com.sun.jna.Pointer owner;
        private final Path directory;

        /** Construct on the EDT for a displayed window, or pass nulls during startup. */
        public Dialogs(java.awt.Window parent, Path directory) {
            this.parent = parent;
            this.directory = directory;
            owner = parent == null ? null : com.sun.jna.Native.getWindowPointer(parent);
        }
        public int missingDefault(Path path) {
            return onSwing(() -> JOptionPane.showOptionDialog(parent, "No default session at " + path,
                    "Link Manager", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null,
                    new String[]{"Create", "Import", "Cancel"}, "Create"));
        }

        public boolean openExisting(String error) {
            return onSwing(() -> JOptionPane.showOptionDialog(parent, error, "Link Manager startup",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.ERROR_MESSAGE, null,
                    new String[]{"Open Existing File", "Cancel"}, "Open Existing File") == 0);
        }

        public Path choose() throws IOException {
            return SessionDialogs.choose(false, "Open Existing File", owner, directory);
        }

        public int recovery(String source, long published) {
            String time = published == 0 ? "Interrupted save" : new java.util.Date(published).toString();
            return onSwing(() -> JOptionPane.showOptionDialog(parent,
                    "Recover unsaved changes?\n" + source + "\n" + time
                            + "\n\nRecover opens Save As. Discard permanently removes this copy.",
                    "Link Manager recovery", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE,
                    null, new String[]{"Recover", "Discard", "Cancel Startup"}, "Recover"));
        }

        public Path saveAs(boolean conversion) throws IOException {
            return SessionDialogs.choose(true, conversion ? "Save Converted Session As" :
                    parent == null ? "Save Recovered Session As" : "Save New Session As", owner, directory);
        }

        public boolean overwrite(Path selected) {
            return replace("Replace the contents of this file?", selected);
        }

        public boolean replaceActive(Path selected) {
            return replace("This is the currently active session. Replace all its saved contents?", selected);
        }

        private boolean replace(String question, Path selected) {
            return onSwing(() -> JOptionPane.showOptionDialog(parent,
                    question + "\n" + selected + "\nThis cannot be undone.",
                    "Confirm replacement", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE,
                    null, new String[]{"Replace", "Cancel"}, "Cancel") == 0);
        }

        public boolean convert(Path source) {
            return onSwing(() -> JOptionPane.showConfirmDialog(parent,
                    "This session file was generated by a legacy version of Link Manager and must be converted "
                            + "to the latest format before it can be opened. Would you like to convert it now?",
                    "Convert session", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION);
        }

        public void skipped(List<String> entries) {
            onSwing(() -> {
                JOptionPane.showMessageDialog(parent, "Skipped unsupported CUSTOM_VAR entries:\n"
                        + String.join("\n", entries), "Conversion complete", JOptionPane.INFORMATION_MESSAGE);
                return null;
            });
        }

        public void error(String message) {
            onSwing(() -> {
                JOptionPane.showMessageDialog(parent, message, "Link Manager", JOptionPane.ERROR_MESSAGE);
                return null;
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
