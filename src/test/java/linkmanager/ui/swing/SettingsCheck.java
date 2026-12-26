package linkmanager.ui.swing;

import java.awt.*;
import java.nio.file.*;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import javax.swing.*;
import linkmanager.SessionServices;
import linkmanager.application.port.LogSettings;
import linkmanager.application.port.Appearance;
import linkmanager.application.session.SessionManager;
import linkmanager.storage.settings.StartupSettings;
import linkmanager.storage.xml.DefaultSessionFactory;

/** Exercise the real modal settings controls with a scripted picker and disposable XML files. */
public final class SettingsCheck {
    private static MainWindow frame;
    private static SettingsDialog dialog;
    private static volatile Path choice;

    /** Apply preferences through the dialog and inspect their effects on the window and portable files. */
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("settings-ui");
        Path original = Files.write(root.resolve("session.xml"), DefaultSessionFactory.contents());
        Path valid = Files.write(root.resolve("second.xml"), DefaultSessionFactory.contents());
        choice = Files.write(root.resolve("invalid.xml"), new byte[]{1});
        StartupSettings.installDefaults(root);
        try (SessionManager manager = SessionServices.manager(root)) {
            manager.open(original);
            java.util.concurrent.atomic.AtomicBoolean fail = new java.util.concurrent.atomic.AtomicBoolean(true);
            try {
                SwingUtilities.invokeLater(() -> {
                    AppearanceStyle.install(Appearance.DEFAULT);
                    frame = new MainWindow(manager, owner -> (save, title, directory) -> choice, target -> Optional.empty());
                    frame.enableSettings(LogSettings.DEFAULT, Appearance.DEFAULT, false,
                            (a,b,c,d,e,f) -> {
                                if (fail.getAndSet(false)) throw new java.io.IOException("Injected failure");
                                StartupSettings.savePreferences(root,a,b,c,d,e,f);
                            }, v -> {}, root.resolve("logs"));
                    frame.setVisible(true);
                    JMenu edit = frame.getJMenuBar().getMenu(1);
                    JMenuItem item = edit.getItem(edit.getItemCount() - 1);
                    assert KeyStroke.getKeyStroke("ctrl COMMA").equals(item.getAccelerator());
                    item.doClick(0);
                });
                await(() -> {
                    for (Window window : frame.getOwnedWindows()) {
                        if (window instanceof SettingsDialog && window.isShowing()) {
                            dialog = (SettingsDialog) window;
                            return true;
                        }
                    }
                    return false;
                });
                await(() -> click("Browse…"));
                await(() -> choice.toString().equals(path()) && switchSession());
                dismissError();
                assert StartupSettings.read(root).equals(original);
                choice = valid;
                await(() -> original.toString().equals(path()) && frame.listAt(0).isEnabled() && click("Browse…"));
                await(() -> valid.toString().equals(path()));
                await(() -> {
                    JTabbedPane pages = find(dialog, JTabbedPane.class, null);
                    JComboBox<?> level = find(pages.getComponentAt(2), JComboBox.class, null);
                    JComboBox<?> theme = find(pages.getComponentAt(1), JComboBox.class, null);
                    assert theme.getSelectedItem() == Appearance.Theme.SYSTEM;
                    theme.setSelectedItem(Appearance.Theme.DARK);
                    JComboBox<?> size = (JComboBox<?>) theme.getParent().getComponent(3);
                    assert size.getSelectedIndex() == 0;
                    size.setSelectedItem("16 pt");
                    assert !level.isEditable() && level.getSelectedItem() == LogSettings.Level.ERROR;
                    level.setSelectedItem(LogSettings.Level.DEBUG);
                    return applyPreferences();
                });
                dismissError();
                assert StartupSettings.read(root).equals(original);
                assert manager.path().equals(original);
                await(() -> valid.toString().equals(path()) && applyPreferences());
                await(() -> valid.toString().equals(path()) && switchSession());
                await(() -> click("Restore Default Layout"));
                assert StartupSettings.read(root).equals(valid);
                Appearance style = StartupSettings.appearance(root, s -> {});
                assert style.theme == Appearance.Theme.DARK && style.points == 16;
                await(() -> frame.getJMenuBar().getMenu(1).getFont().getSize() == 16);
                assert StartupSettings.diagnostics(root, s -> {}).level == LogSettings.Level.DEBUG;
                await(() -> click("Apply"));
                await(() -> {
                    JTabbedPane pages = find(dialog, JTabbedPane.class, null);
                    JComboBox<?> theme = find(pages.getComponentAt(1), JComboBox.class, null);
                    if (!theme.isEnabled()) return false;
                    assert theme.getSelectedItem() == Appearance.Theme.DARK;
                    java.awt.Color inactive = UIManager.getColor("TabbedPane.unselectedBackground");
                    assert inactive.equals(UIManager.getColor("window"));
                    assert pages.getForeground().getGreen() - inactive.getGreen() > 150;
                    assert frame.getJMenuBar().getMenu(1).getFont().getSize() == 16;
                    theme.setSelectedItem(Appearance.Theme.LIGHT);
                    return click("Apply");
                });
                await(() -> {
                    JTabbedPane pages = find(dialog, JTabbedPane.class, null);
                    JComboBox<?> theme = find(pages.getComponentAt(1), JComboBox.class, null);
                    if (!theme.isEnabled()) return false;
                    assert UIManager.getColor("Panel.background").getRed() > 150;
                    theme.setSelectedItem(Appearance.Theme.SYSTEM);
                    ((JComboBox<?>) theme.getParent().getComponent(3)).setSelectedIndex(0);
                    return click("Apply");
                });
                await(() -> click("Cancel"));
                Appearance restored = StartupSettings.appearance(root, s -> {});
                assert restored.theme == Appearance.Theme.SYSTEM && restored.points == 0;
                assert UIManager.getLookAndFeel().getClass().getName().equals(UIManager.getSystemLookAndFeelClassName());
                assert !manager.editor().hasPendingChanges();
                System.out.println("Passed settings menu, invalid candidate rollback, successful switch, themes, font sizes and layout reset");
            } finally {
                SwingUtilities.invokeAndWait(() -> { if (frame != null) frame.dispose(); });
            }
        }
    }

    private static boolean switchSession() {
        JList<?> old = frame.listAt(0);
        if (!click("Apply")) return false;
        assert frame.isSwitching() && !old.isEnabled();
        return true;
    }

    private static boolean applyPreferences() {
        JButton apply = find(dialog, JButton.class, "Apply");
        if (!apply.isEnabled()) return false;
        SwingUtilities.invokeLater(() -> {
            for (Window window : dialog.getOwnedWindows()) {
                if (window.isShowing()) find(window, JOptionPane.class, null).setValue("Apply preferences first");
            }
        });
        apply.doClick(0);
        return true;
    }

    private static void dismissError() throws Exception {
        await(() -> {
            for (Window window : dialog.getOwnedWindows()) {
                if (window.isShowing() && find(window, JOptionPane.class, null) != null) {
                    window.dispose();
                    return true;
                }
            }
            return false;
        });
    }

    /** Read the displayed session path for comparison with the active fixture. */
    private static String path() {
        return find(dialog, JTextField.class, null).getText();
    }

    /** Click the expected button, returning false while the dialog has disabled it. */
    private static boolean click(String name) {
        JButton button = find(dialog, JButton.class, name);
        if (!button.isEnabled()) return false;
        button.doClick(0);
        return true;
    }

    /** Search nested controls by type and name to avoid dependence on dialog coordinates. */
    private static <T> T find(Component node, Class<T> type, String name) {
        if (type.isInstance(node) && (name == null || name.equals(((JButton) node).getText()))) return type.cast(node);
        if (node instanceof Container) {
            for (Component child : ((Container) node).getComponents()) {
                T found = find(child, type, name);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Poll with a deadline so a missing UI transition fails the check instead of hanging it. */
    private static void await(Callable<Boolean> condition) throws Exception {
        for (int i = 0; i < 250; i++) {
            FutureTask<Boolean> check = new FutureTask<>(condition);
            SwingUtilities.invokeAndWait(check);
            if (check.get()) return;
            Thread.sleep(40);
        }
        throw new AssertionError("Settings operation timed out");
    }
}
