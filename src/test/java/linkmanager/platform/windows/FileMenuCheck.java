package linkmanager.platform.windows;

import java.awt.event.WindowEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.FutureTask;
import java.util.function.BooleanSupplier;
import javax.swing.JMenu;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import linkmanager.SessionServices;
import linkmanager.application.session.SessionManager;
import linkmanager.storage.session.SessionStore;
import linkmanager.ui.swing.MainWindow;

/** Interactive desktop only. Exercise the displayed window and its owned native dialogs. */
public final class FileMenuCheck {
    private MainWindow frame;
    private JMenu file;
    private JTabbedPane tabs;

    /** Poll Swing state on the EDT with a bounded wait outside it. */
    private void await(BooleanSupplier condition) throws Exception {
        for (int i = 0; i < 160; i++) {
            FutureTask<Boolean> task = new FutureTask<>(condition::getAsBoolean);
            SwingUtilities.invokeLater(task);
            if (task.get()) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Window did not finish the command");
    }

    /** Activate a file menu entry and drive its picker toward the requested path. */
    private void select(int index, Path path) throws Exception {
        DialogCheck.drive(index == 0 ? "Save New Session As" : "Open Existing File", path, false, () -> {
            SwingUtilities.invokeAndWait(() -> {
                file.getItem(index).doClick();
                assert !frame.isEnabled();
                frame.dispatchEvent(new WindowEvent(frame, WindowEvent.WINDOW_CLOSING));
            });
            await(() -> frame.isEnabled() && frame.isDisplayable());
        });
    }

    /** Verify the displayed window follows successful file changes and survives cancellation. */
    private void exercise(Path program) throws Exception {
        Path local = program.resolve("session.xml");
        Path fresh = program.resolve("fresh \u2603.xml");
        try (SessionStore ignored = new SessionStore(program, local, true)) {
            // Reserve the initial fixture before opening the UI.
        }
        try (SessionManager manager = SessionServices.manager(program)) {
            manager.open(local);
            manager.editor().commands(0).renameTab("Original");
            manager.editor().save();
            SwingUtilities.invokeAndWait(() -> {
                frame = new MainWindow(manager, linkmanager.platform.windows.SessionDialogs::bind,
                        target -> { throw new AssertionError("Unexpected launch"); });
                frame.setVisible(true);
                tabs = (JTabbedPane) ((JSplitPane) frame.getContentPane()).getTopComponent();
                file = frame.getJMenuBar().getMenu(0);
                assert file.getItem(0).getAccelerator().equals(KeyStroke.getKeyStroke("ctrl N"));
                assert file.getItem(1).getAccelerator().equals(KeyStroke.getKeyStroke("ctrl O"));
                assert file.getItem(3).getAccelerator().equals(KeyStroke.getKeyStroke("ctrl S"));
                assert file.getItem(5).getAccelerator().equals(KeyStroke.getKeyStroke("alt F4"));
            });
            select(0, fresh);
            await(() -> tabs.getTitleAt(0).equals("Default"));
            select(1, local);
            await(() -> tabs.getTitleAt(0).equals("Original"));
            select(1, local);
            SwingUtilities.invokeAndWait(() -> {
                manager.editor().commands(0).renameTab("Changed");
                frame.getJMenuBar().getMenu(1).getItem(0).doClick();
                assert tabs.getTitleAt(0).equals("Original");
                frame.dispatchEvent(new WindowEvent(frame, WindowEvent.WINDOW_CLOSING));
            });
            await(() -> !frame.isDisplayable());
            assert manager.editor() == null;
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (frame != null) {
                    frame.dispose();
                }
            });
        }
    }

    /** Create an isolated program directory for the menu and picker interactions. */
    public static void main(String[] args) throws Exception {
        new FileMenuCheck().exercise(Files.createTempDirectory("file menu "));
        System.out.println("File menu passed");
    }
}
