package linkmanager.ui.swing;

import java.util.*;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.*;
import linkmanager.application.launch.WindowsCommandLine;
import linkmanager.application.session.SessionValidator;
import linkmanager.model.Link;
import linkmanager.model.target.ApplicationTarget;
import linkmanager.model.target.LinkTarget;

/** Collects literal targets on the EDT. Each APP argument has its own editable row. */
final class LinkDialog {
    private final JTextField name = new JTextField(36);
    private final JTextArea target = new JTextArea(3, 36);
    private final JTextField directory = new JTextField();
    private final JComboBox<String> type = new JComboBox<>(new String[]{"PATH","WEB","APP","CMD"});
    private final DefaultListModel<String> arguments = new DefaultListModel<>();
    private final JList<String> list = new JList<>(arguments);
    /** Distinguish an intentional command choice from a type inferred while typing. */
    private boolean explicitCommand;
    private String currentType;
    /** Suppress recursive change handling during programmatic field updates. */
    private boolean updating;
    private boolean browsing;
    private boolean suggestName;
    private boolean settingName;

    /** Route insertions, removals and attribute changes through one update callback. */
    private static void onChange(JTextComponent field, Runnable action) {
        field.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent event) { action.run(); }
            public void removeUpdate(DocumentEvent event) { action.run(); }
            public void changedUpdate(DocumentEvent event) { action.run(); }
        });
    }

    /** Derive a label from the executable or address. Incomplete input has no suggestion yet. */
    private String targetName() {
        String value = target.getText().trim();
        if (value.isEmpty()) return "";
        try {
            LinkTarget.Kind kind = LinkTarget.Kind.valueOf(currentType);
            if (kind == LinkTarget.Kind.APP || kind == LinkTarget.Kind.CMD) {
                value = WindowsCommandLine.parse(value, null).value;
            }
            return LinkNames.suggest(kind, value);
        } catch (IllegalArgumentException incomplete) {
            return "";
        }
    }

    /** Update only an automatic label and keep the document listener from treating it as manual input. */
    private void updateName() {
        if (!suggestName) return;
        settingName = true;
        try {
            name.setText(targetName());
        } finally {
            settingName = false;
        }
    }

    /** Interpret a full replacement while leaving partial edits and manual overrides alone. */
    private final class TargetPaste extends DocumentFilter {
        @Override public void replace(FilterBypass bypass, int offset, int length, String text,
                AttributeSet attributes) throws BadLocationException {
            if (!updating && text != null && text.length() > 1 && offset == 0 && length == bypass.getDocument().getLength()
                    && !explicitCommand) {
                LinkTarget parsed;
                try {
                    parsed = WindowsCommandLine.inferTarget(text, null);
                } catch (IllegalArgumentException incomplete) {
                    // Leave incomplete quotes editable. Validate the completed line on OK.
                    super.replace(bypass, offset, length, text, attributes);
                    return;
                }
                updating = true;
                try {
                    super.replace(bypass, offset, length, parsed.value, attributes);
                } finally {
                    updating = false;
                }
                selectInferred(parsed.kind.name());
                updateName();
                if (parsed instanceof ApplicationTarget) {
                    List<String> incoming = ((ApplicationTarget) parsed).arguments;
                    if (!browsing || !incoming.isEmpty()) {
                        arguments.clear();
                        incoming.forEach(arguments::addElement);
                    }
                }
                return;
            }
            super.replace(bypass, offset, length, text, attributes);
        }
    }

    /** Reconsider the type while typing without interpreting arbitrary text as a shell command. */
    private void targetChanged() {
        String value = target.getText();
        if (value.trim().isEmpty()) return;
        try {
            LinkTarget inferred = WindowsCommandLine.inferTarget(value, null);
            if (inferred.kind == LinkTarget.Kind.WEB || !"CMD".equals(currentType)) {
                selectInferred(inferred.kind.name());
            }
        } catch (IllegalArgumentException incomplete) {
            // Wait for the closing quote before reinterpreting a command line.
        }
    }

    /** Reflect inference in the selector without marking it as an explicit user choice. */
    private void selectInferred(String selected) {
        if (selected.equals(currentType)) return;
        explicitCommand = false;
        updating = true;
        try {
            type.setSelectedItem(selected);
        } finally {
            updating = false;
        }
    }

    /** A manual choice keeps the value only when the inline editor permits that conversion. */
    private void changeType(String selected) {
        explicitCommand = "CMD".equals(selected);
        String value = target.getText();
        if (value.isEmpty() || selected.equals(currentType)) return;
        if ("WEB".equals(selected) && LinkTarget.infer(value) == LinkTarget.Kind.WEB) return;
        LinkTarget current = LinkTarget.of(currentType, value, Collections.emptyList(), null);
        LinkTarget converted = SessionEditingController.availableTargets(current).stream()
                .filter(candidate -> candidate.kind.name().equals(selected))
                .findFirst().orElse(null);
        updating = true;
        try {
            if (converted == null) {
                target.setText("");
            } else if (converted instanceof ApplicationTarget) {
                target.setText(converted.value);
                arguments.clear();
                ((ApplicationTarget) converted).arguments.forEach(arguments::addElement);
            }
        } finally {
            updating = false;
        }
    }

    /** Copy a successful chooser result into the requested field and leave cancellation untouched. */
    private void browse(java.util.function.Consumer<String> field, int mode) {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileSelectionMode(mode);
        if (chooser.showOpenDialog(target) == JFileChooser.APPROVE_OPTION) {
            browsing = true;
            try {
                field.accept(chooser.getSelectedFile().getAbsolutePath());
            } finally {
                browsing = false;
            }
        }
    }


    /** Edit one literal argument independently of command-line quoting. */
    private void argument(int index) {
        JTextArea value = new JTextArea(index < 0 ? "" : arguments.get(index), 3, 32);
        if (JOptionPane.showConfirmDialog(target, new JScrollPane(value), "Literal argument (may be empty)",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
            if (index < 0) arguments.addElement(value.getText());
            else arguments.set(index, value.getText());
        }
    }

    /** Return null on cancellation, retaining the original identity for target edits. */
    Link show(java.awt.Component parent, Link old) {
        if (old != null) {
            name.setText(old.name);
            type.setSelectedItem(old.target.kind.name());
            target.setText(old.target.value);
            if (old.target instanceof ApplicationTarget) {
                ApplicationTarget app = (ApplicationTarget) old.target;
                directory.setText(app.workingDirectory);
                app.arguments.forEach(arguments::addElement);
            }
        }
        if (old == null) target.setText("C:\\Program Files\\Example\\Example.txt");
        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.add(new JLabel("Display name"));
        form.add(name);
        form.add(new JLabel("Target type"));
        form.add(type);
        JLabel label = new JLabel();
        form.add(label);
        form.add(new JScrollPane(target));
        JButton browse = new JButton("Browse...");
        browse.addActionListener(e -> browse(target::setText, "APP".equals(type.getSelectedItem())
                ? JFileChooser.FILES_ONLY : JFileChooser.FILES_AND_DIRECTORIES));
        form.add(browse);
        JPanel app = new JPanel();
        app.setLayout(new BoxLayout(app, BoxLayout.Y_AXIS));
        app.add(new JLabel("Arguments in order"));
        list.setVisibleRowCount(4);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override public java.awt.Component getListCellRendererComponent(JList<?> l, Object v,
                    int i, boolean selected, boolean focus) {
                return super.getListCellRendererComponent(l, (i + 1) + ". [" + v + "]", i, selected, focus);
            }
        });
        app.add(new JScrollPane(list));
        JPanel buttons = new JPanel();
        JButton add = new JButton("Add"), edit = new JButton("Edit"), remove = new JButton("Remove");
        add.addActionListener(e -> argument(-1));
        edit.addActionListener(e -> { if (!list.isSelectionEmpty()) argument(list.getSelectedIndex()); });
        remove.addActionListener(e -> { if (!list.isSelectionEmpty()) arguments.remove(list.getSelectedIndex()); });
        buttons.add(add);
        buttons.add(edit);
        buttons.add(remove);
        app.add(buttons);
        app.add(new JLabel("Working directory (optional)"));
        app.add(directory);
        JButton choose = new JButton("Choose directory...");
        choose.addActionListener(e -> browse(directory::setText, JFileChooser.DIRECTORIES_ONLY));
        app.add(choose);
        form.add(app);
        Runnable updateFields = () -> {
            LinkTarget.Kind kind = LinkTarget.Kind.valueOf((String) type.getSelectedItem());
            label.setText(new String[]{"File or folder","HTTP or HTTPS URL","Executable","Command text"}[kind.ordinal()]);
            app.setVisible(kind == LinkTarget.Kind.APP);
            browse.setVisible(kind == LinkTarget.Kind.PATH || kind == LinkTarget.Kind.APP);
            if (form.isShowing()) SwingUtilities.getWindowAncestor(form).pack();
        };
        currentType = (String) type.getSelectedItem();
        updateFields.run();
        type.addActionListener(e -> {
            String selected = (String) type.getSelectedItem();
            if (!updating) changeType(selected);
            if ("APP".equals(currentType) && !"APP".equals(selected)) arguments.clear();
            currentType = selected;
            if (!updating) updateName();
            updateFields.run();
        });
        ((AbstractDocument) target.getDocument()).setDocumentFilter(new TargetPaste());
        if (old == null) {
            suggestName = true;
            onChange(name, () -> {
                if (!settingName) suggestName = false;
            });
        }
        onChange(target, () -> {
            if (updating) return;
            targetChanged();
            updateName();
        });
        while (JOptionPane.showConfirmDialog(parent, form, old == null ? "Add Link" : "Edit Link",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            boolean executable = "APP".equals(type.getSelectedItem());
            try {
                String value = target.getText();
                if (executable && (old == null || !value.equals(old.target.value))) {
                    LinkTarget parsed = WindowsCommandLine.inferTarget(value, null);
                    if (parsed instanceof ApplicationTarget) {
                        ApplicationTarget appTarget = (ApplicationTarget) parsed;
                        value = appTarget.value;
                        if (!appTarget.arguments.isEmpty()) {
                            target.setText(value);
                            arguments.clear();
                            appTarget.arguments.forEach(arguments::addElement);
                        }
                    }
                }
                Link result = new Link(old == null ? UUID.randomUUID().toString() : old.id,
                        name.getText(), (String) type.getSelectedItem(), value,
                        executable ? Collections.list(arguments.elements()) : Collections.emptyList(),
                        executable && !directory.getText().isEmpty() ? directory.getText() : null);
                return result.equals(old) ? old : SessionValidator.validate(result);
            } catch (IllegalArgumentException invalid) {
                JOptionPane.showMessageDialog(parent, invalid.getMessage());
            }
        }
        return null;
    }
}
