import java.awt.*;
import java.awt.event.WindowEvent;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javax.swing.*;
import linkmanager.LinkManagerApp;

/** Standalone Swing driver for disposable extractions. Never included in the application JAR. */
public final class PortableSmoke {
    private static <T> T await(String step, Callable<T> probe) throws Exception {
        for (int i = 0; i < 200; i++) {
            FutureTask<T> task = new FutureTask<>(probe);
            EventQueue.invokeLater(task);
            T result = task.get(10, TimeUnit.SECONDS);
            if (result != null) return result;
            Thread.sleep(50);
        }
        throw new AssertionError("Timeout waiting for " + step);
    }

    private static <T> T find(Component component, Class<T> type) {
        if (type.isInstance(component)) return type.cast(component);
        if (component instanceof Container) {
            for (Component child : ((Container) component).getComponents()) {
                T result = find(child, type);
                if (result != null) return result;
            }
        }
        return null;
    }

    /** Interact only with dialogs in this JVM, independent of desktop focus and UI language. */
    private static JOptionPane prompt(String text) throws Exception {
        return await(text, () -> {
            for (Window w : Window.getWindows()) {
                if (!(w instanceof JDialog) || !w.isShowing()) continue;
                JOptionPane pane = find(w, JOptionPane.class);
                if (pane == null) continue;
                if (!String.valueOf(pane.getMessage()).contains(text)) {
                    throw new AssertionError("Unexpected prompt: " + pane.getMessage());
                }
                return pane;
            }
            return null;
        });
    }

    private static void choose(String message, String choice) throws Exception {
        JOptionPane pane = prompt(message);
        EventQueue.invokeAndWait(() -> {
            for (Object option : pane.getOptions()) {
                if (choice.equals(option)) {
                    pane.setValue(option);
                    return;
                }
            }
            throw new AssertionError("Missing option " + choice);
        });
    }

    private static void checkTab(JFrame frame, String expected) throws Exception {
        await("tab " + expected, () -> expected.equals(find(frame, JTabbedPane.class).getTitleAt(0))
                ? Boolean.TRUE : null);
    }

    /** Exercise real menu actions without sending global keystrokes to the desktop. */
    private static void menu(JFrame frame, int menu, int item, String label) {
        EventQueue.invokeLater(() -> {
            JMenuItem action = frame.getJMenuBar().getMenu(menu).getItem(item);
            if (!action.isEnabled() || !action.getText().startsWith(label)) {
                throw new AssertionError("Expected enabled " + label);
            }
            action.doClick();
        });
    }

    private static void history(JFrame frame) throws Exception {
        EventQueue.invokeLater(() -> {
            frame.getJMenuBar().getMenu(2).getItem(0).doClick();
            find(frame, JTabbedPane.class).getActionMap().get("editSelected").actionPerformed(null);
        });
        JOptionPane rename = prompt("Rename Tab");
        EventQueue.invokeAndWait(() -> {
            rename.setInputValue("Saved café");
            rename.setValue(JOptionPane.OK_OPTION);
        });
        checkTab(frame, "Saved café");
        String[] labels = {"New", "Open", "", "Save", "", "Exit"};
        for (int item : new int[]{0, 1, 3, 5}) {
            menu(frame, 0, item, labels[item]);
            choose("Save changes", "Cancel");
            checkTab(frame, "Saved café");
        }
        menu(frame, 1, 0, "Undo \"");
        checkTab(frame, "Portable smoke");
        menu(frame, 1, 1, "Redo \"");
        checkTab(frame, "Saved café");
        menu(frame, 0, 3, "Save");
        choose("Save changes", "Save");
        await("Save notification", () -> find(frame, JTextArea.class).getText().contains("Session saved.")
                ? Boolean.TRUE : null);
        for (int decision : new int[]{JOptionPane.CANCEL_OPTION, JOptionPane.OK_OPTION}) {
            menu(frame, 1, 2, "Undo All");
            JOptionPane warning = prompt("Restore the session");
            EventQueue.invokeAndWait(() -> warning.setValue(decision));
            checkTab(frame, decision == JOptionPane.OK_OPTION ? "Portable smoke" : "Saved café");
        }
        EventQueue.invokeAndWait(() -> {
            JMenu edit = frame.getJMenuBar().getMenu(1);
            if (edit.getItem(0).isEnabled() || edit.getItem(1).isEnabled()) {
                throw new AssertionError("Undo All left history enabled");
            }
        });
        menu(frame, 0, 5, "Exit");
        choose("Save changes", "Discard");
    }

    private static void exercise(String mode) throws Exception {
        new Thread(() -> LinkManagerApp.main(new String[0]), "portable-startup").start();
        if (mode.equals("cancel")) {
            choose("No default session", "Cancel");
            return;
        }
        if (mode.equals("unavailable")) {
            JOptionPane pane = prompt("custom trial.xml");
            EventQueue.invokeAndWait(() -> {
                java.util.List<?> options = java.util.Arrays.asList(pane.getOptions());
                if (!options.contains("Open Existing File") || !options.contains("Cancel"))
                    throw new AssertionError("Missing fallback actions");
                System.out.println(pane.getMessage());
                pane.setValue("Cancel");
            });
            return;
        }
        if (mode.equals("missing")) {
            JOptionPane pane = prompt("required library is missing");
            EventQueue.invokeAndWait(() -> pane.setValue(JOptionPane.OK_OPTION));
            return;
        }
        boolean create = mode.equals("create");
        if (create) choose("No default session", "Create");
        JFrame frame = await("main window", () -> {
            for (Frame f : Frame.getFrames()) {
                if (f instanceof JFrame && f.isShowing() && f.getTitle().equals("Link Manager")) {
                    return (JFrame) f;
                }
            }
            return null;
        });
        EventQueue.invokeAndWait(() -> {
            JTabbedPane tabs = find(frame, JTabbedPane.class);
            String expected = mode.equals("custom") ? "Custom trial" :
                    create ? "Default" : mode.equals("moved") ? "Saved café" : "Portable smoke";
            if (mode.equals("moved")) {
                JMenu view = frame.getJMenuBar().getMenu(2);
                if (view.getItem(0).isSelected() || !view.getItem(1).isSelected()) {
                    throw new AssertionError("Column visibility did not survive relocation");
                }
            }
            if (!expected.equals(tabs.getTitleAt(0)) || frame.getIconImages().size() != 7) {
                throw new AssertionError("Unexpected tab or frame icons");
            }
            if (create) EventQueue.invokeLater(() -> tabs.getActionMap().get("editSelected").actionPerformed(null));
        });
        if (mode.equals("history")) {
            history(frame);
        } else if (create) {
            JOptionPane rename = prompt("Rename Tab");
            EventQueue.invokeAndWait(() -> {
                rename.setInputValue("Portable smoke");
                rename.setValue(JOptionPane.OK_OPTION);
            });
            EventQueue.invokeLater(() -> frame.dispatchEvent(new WindowEvent(frame, WindowEvent.WINDOW_CLOSING)));
            choose("Save changes", "Save");
        } else {
            EventQueue.invokeAndWait(() -> frame.dispatchEvent(new WindowEvent(frame, WindowEvent.WINDOW_CLOSING)));
        }
        await("shutdown", () -> frame.isDisplayable() ? null : Boolean.TRUE);
    }

    public static void main(String[] args) {
        try {
            exercise(args[0]);
            System.out.println("Passed " + args[0] + " on " + System.getProperty("java.runtime.version")
                    + " " + System.getProperty("os.arch"));
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }
}
