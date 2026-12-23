package linkmanager.ui.swing;

import java.awt.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.function.Function;
import javax.swing.*;
import linkmanager.application.port.FileDialogs;
import linkmanager.application.port.LogSettings;
import linkmanager.application.port.Appearance;
import linkmanager.application.port.LogSettings.Level;

/** EDT-only draft. The owner performs the actual Open and preference commit on a worker. */
final class SettingsDialog extends JDialog {
    private static final long serialVersionUID = 8545430556968768611L;

    private final JComboBox<Appearance.Theme> theme = new JComboBox<>(Appearance.Theme.values());
    private final JComboBox<String> fontSize = new JComboBox<>();
    private final JTextField session = new JTextField(34);
    private final JComboBox<Level> level = new JComboBox<>(Level.values());
    private final JSpinner size = number();
    private final JSpinner files = number();
    private final JLabel status = new JLabel(" ");
    private final JTabbedPane tabs = new JTabbedPane();
    private final JPanel buttons = new JPanel();
    private final MainWindow owner;
    private Path selected;
    private boolean reset, all;

    SettingsDialog(MainWindow owner, Path current, LogSettings settings, Appearance style, boolean repair,
            Function<Window, FileDialogs> dialogs, Path folder) {
        super(owner, "Settings", true);
        this.owner = owner;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        JPanel content = new JPanel(new BorderLayout(8, 10));
        content.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        setContentPane(content);
        session.setEditable(false);
        select(current);
        fontSize.addItem("System default");
        for (int i = Appearance.MIN; i <= Appearance.MAX; i++) fontSize.addItem(i + " pt");
        values(settings, style);

        JButton browse = new JButton("Browse…");
        browse.addActionListener(e -> {
            FileDialogs picker = dialogs.apply(this);
            task(() -> picker.choose(false, "Open Existing File", selected.getParent()));
        });
        tabs.addTab("General", page(group("Session", new JLabel("Session file"),
                row(session, browse), new JLabel("Apply opens the selected session after validation."))));
        JButton layout = new JButton("Restore Default Layout");
        layout.addActionListener(e -> {
            reset = true;
            status.setText("Click Apply or OK to restore the layout.");
        });
        JLabel themeLabel = new JLabel("Application theme");
        themeLabel.setLabelFor(theme);
        JLabel sizeLabel = new JLabel("Font size");
        sizeLabel.setLabelFor(fontSize);
        tabs.addTab("Appearance", page(group("Display", row(themeLabel, theme, sizeLabel, fontSize)),
                group("Window and columns",
                new JLabel("Reset window size, position, divider and column widths."),
                row(layout))));
        JButton directory = new JButton("Open Log Folder");
        directory.addActionListener(e -> task(() -> {
            Desktop.getDesktop().open(Files.createDirectories(folder).toFile());
            return null;
        }));
        tabs.addTab("Logging", page(group("Diagnostic output", row(new JLabel("Logging level"), level, directory)),
                group("File retention", row(new JLabel("Maximum file size (MB)"), size,
                        new JLabel("Maximum files"), files))));
        content.add(tabs);
        if (repair) {
            tabs.setSelectedIndex(2);
            status.setText("Invalid INI settings. Review these values and click Apply to repair.");
        }
        JButton defaults = new JButton("Restore Defaults");
        defaults.addActionListener(e -> {
            if (JOptionPane.showConfirmDialog(this,
                    "Reset appearance, logging, layout and column visibility? Your session will stay open.",
                    "Restore Defaults", JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
                select(currentSession);
                values(LogSettings.DEFAULT, Appearance.DEFAULT);
                reset = all = true;
                status.setText("Click Apply or OK to restore defaults.");
            }
        });
        JButton ok = new JButton("OK"), cancel = new JButton("Cancel"), apply = new JButton("Apply");
        ok.addActionListener(e -> apply(true));
        apply.addActionListener(e -> apply(false));
        cancel.addActionListener(e -> dispose());
        buttons.setLayout(new BoxLayout(buttons, BoxLayout.X_AXIS));
        buttons.add(defaults);
        buttons.add(Box.createHorizontalGlue());
        for (JButton button : new JButton[]{ok, cancel, apply}) {
            buttons.add(Box.createHorizontalStrut(6));
            buttons.add(button);
        }
        JPanel bottom = new JPanel(new BorderLayout(0, 8));
        bottom.add(status, BorderLayout.NORTH);
        bottom.add(buttons);
        content.add(bottom, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(ok);
        currentSession = current;
        pack();
        setMinimumSize(getSize());
        setLocationRelativeTo(owner);
    }

    private Path currentSession;

    /** Stage a session choice for Apply without switching the active editor. */
    private void select(Path path) {
        selected = path;
        session.setText(path.toString());
        session.setToolTipText(path.toString());
        session.setCaretPosition(0);
    }

    /** Build a numeric editor for positive logging limits. */
    private static JSpinner number() {
        JSpinner spinner = new JSpinner(new SpinnerNumberModel(5, 1, Integer.MAX_VALUE, 1));
        JFormattedTextField field = ((JSpinner.DefaultEditor) spinner.getEditor()).getTextField();
        field.setColumns(6);
        field.setFocusLostBehavior(JFormattedTextField.PERSIST);
        return spinner;
    }

    /** Recalculate the dialog's minimum size for both larger and smaller fonts. */
    void refreshStyle() {
        SwingUtilities.updateComponentTreeUI(this);
        setMinimumSize(null);
        pack();
        setMinimumSize(getSize());
        setLocationRelativeTo(owner);
    }

    /** Populate the appearance and logging controls from one set of preferences. */
    private void values(LogSettings value, Appearance style) {
        theme.setSelectedItem(style.theme);
        fontSize.setSelectedIndex(style.points == 0 ? 0 : style.points - Appearance.MIN + 1);
        level.setSelectedItem(value.level);
        size.setValue(value.sizeMB);
        files.setValue(value.files);
    }

    private static JPanel row(Component... controls) {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
        for (Component control : controls) panel.add(control);
        return panel;
    }

    private static JPanel group(String title, Component... rows) {
        JPanel panel = new JPanel(new GridLayout(0, 1));
        panel.setBorder(BorderFactory.createTitledBorder(title));
        for (Component control : rows) panel.add(control);
        return panel;
    }

    private static JPanel page(Component... groups) {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        for (Component group : groups) panel.add(group);
        return panel;
    }

    /** Validate pending numeric text before handing one consistent request to the owner. */
    private void apply(boolean close) {
        try {
            size.commitEdit();
            files.commitEdit();
            LogSettings next = new LogSettings((Level) level.getSelectedItem(),
                    (Integer) size.getValue(), (Integer) files.getValue());
            working(true);
            int index = fontSize.getSelectedIndex();
            Appearance style = new Appearance((Appearance.Theme) theme.getSelectedItem(),
                    index == 0 ? 0 : index + Appearance.MIN - 1);
            owner.applySettings(this, selected, next, style, reset, all, close);
        } catch (java.text.ParseException | IllegalArgumentException invalid) {
            working(false);
            tabs.setSelectedIndex(2);
            status.setText("Enter positive whole numbers for file size and file count.");
        }
    }

    /** Prevent overlapping requests while the current operation is running. */
    private void working(boolean active) {
        setDefaultCloseOperation(active ? DO_NOTHING_ON_CLOSE : DISPOSE_ON_CLOSE);
        enableTree(getContentPane(), !active);
        status.setText(active ? "Working…" : " ");
    }

    /** Update nested controls as well as their containers. */
    private static void enableTree(Component control, boolean enabled) {
        control.setEnabled(enabled);
        if (control instanceof Container) {
            for (Component child : ((Container) control).getComponents()) enableTree(child, enabled);
        }
    }

    /** Run filesystem work away from the event thread and present its result on Swing. */
    private void task(Callable<Path> operation) {
        working(true);
        new SwingWorker<Path, Void>() {
            @Override protected Path doInBackground() throws Exception { return operation.call(); }
            @Override protected void done() {
                working(false);
                try {
                    Path choice = get();
                    if (choice != null) select(choice);
                } catch (Exception failure) {
                    JOptionPane.showMessageDialog(SettingsDialog.this, failure.getMessage(),
                            "Settings", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    /** Reconcile the active path after the worker returns and keep failures visible for correction. */
    void completed(Path active, boolean close, Throwable failure) {
        completed(active, close, failure, false);
    }

    /** Keep a staged session choice separate from the last verified session. */
    void completed(Path active, boolean close, Throwable failure, boolean staged) {
        if (!staged) currentSession = active;
        select(active);
        working(false);
        if (failure != null) {
            JOptionPane.showMessageDialog(this, failure.getMessage(), "Settings", JOptionPane.ERROR_MESSAGE);
        } else if (close) {
            dispose();
        }
    }

    /** Mark the submitted preferences as applied for subsequent edits. */
    void applied() {
        reset = all = false;
        status.setText(selected.equals(currentSession) ? "Settings applied."
                : "Preferences saved. Apply again to open the selected session.");
    }
}
