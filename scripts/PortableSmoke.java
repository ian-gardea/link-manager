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

    private static void exercise(String mode) throws Exception {
        new Thread(() -> LinkManagerApp.main(new String[0]), "portable-startup").start();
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
            String expected = create ? "Default" : "Portable smoke";
            if (!expected.equals(tabs.getTitleAt(0)) || frame.getIconImages().size() != 7) {
                throw new AssertionError("Unexpected tab or frame icons");
            }
            if (create) EventQueue.invokeLater(() -> tabs.getActionMap().get("editSelected").actionPerformed(null));
        });
        if (create) {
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
