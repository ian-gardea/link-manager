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
    private boolean automatic;
    private boolean updating;
    private Runnable updateFields;
    private ApplicationTarget commandConversion;
    private boolean browsing;

    /** Interpret a full replacement while leaving partial edits and manual overrides alone. */
    private final class TargetPaste extends DocumentFilter {
        @Override public void replace(FilterBypass bypass, int offset, int length, String text,
                AttributeSet attributes) throws BadLocationException {
            if (!updating && text != null && text.length() > 1 && offset == 0 && length == bypass.getDocument().getLength()
                    && (automatic || "APP".equals(type.getSelectedItem()))) {
                LinkTarget parsed;
                try {
                    parsed = WindowsCommandLine.inferTarget(text, null);
                } catch (IllegalArgumentException incomplete) {
                    // Leave incomplete quotes editable. Validate the completed line on OK.
                    super.replace(bypass, offset, length, text, attributes);
                    return;
                }
                if (automatic || parsed instanceof ApplicationTarget) {
                    updating = true;
                    try {
                        super.replace(bypass, offset, length, parsed.value, attributes);
                    } finally {
                        updating = false;
                    }
                    refreshTypes(parsed.kind.name());
                    if (parsed instanceof ApplicationTarget) {
                        List<String> incoming = ((ApplicationTarget) parsed).arguments;
                        if (!browsing || !incoming.isEmpty()) {
                            arguments.clear();
                            incoming.forEach(arguments::addElement);
                        }
                    }
                    return;
                }
            }
            super.replace(bypass, offset, length, text, attributes);
        }
    }

    private void targetChanged() {
        if (updating) return;
        String value = target.getText();
        String selected = (String) type.getSelectedItem();
        if (!value.trim().isEmpty()) {
            try {
                if (!automatic || "CMD".equals(selected) || !arguments.isEmpty() || !directory.getText().isEmpty()) {
                    SessionValidator.validateTarget(LinkTarget.of(selected, value, Collections.emptyList(), null));
                } else {
                    selected = WindowsCommandLine.inferTarget(value, null).kind.name();
                }
            } catch (IllegalArgumentException incomplete) {
                // Keep an unfinished value editable without ever inferring CMD.
                selected = LinkTarget.infer(value).name();
            }
        }
        refreshTypes(selected);
    }

    private void refreshTypes(String selected) {
        String value = target.getText();
        String previous = (String) type.getSelectedItem();
        if ("APP".equals(previous) && !"APP".equals(selected)) arguments.clear();
        DefaultComboBoxModel<String> choices = new DefaultComboBoxModel<>();
        commandConversion = null;
        if (value.trim().isEmpty()) {
            for (LinkTarget.Kind kind : LinkTarget.Kind.values()) choices.addElement(kind.name());
        } else {
            LinkTarget current = LinkTarget.of(selected, value, Collections.emptyList(), null);
            for (LinkTarget candidate : SessionEditingController.availableTargets(current)) {
                choices.addElement(candidate.kind.name());
                if (current.kind == LinkTarget.Kind.CMD && candidate instanceof ApplicationTarget) {
                    commandConversion = (ApplicationTarget) candidate;
                }
            }
        }
        choices.setSelectedItem(selected);
        updating = true;
        try {
            type.setModel(choices);
        } finally {
            updating = false;
        }
        if (!selected.equals(previous)) updateFields.run();
    }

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
        updateFields = () -> {
            LinkTarget.Kind kind = LinkTarget.Kind.valueOf((String) type.getSelectedItem());
            label.setText(new String[]{"File or folder","HTTP or HTTPS URL","Executable","Command text"}[kind.ordinal()]);
            app.setVisible(kind == LinkTarget.Kind.APP);
            browse.setVisible(kind == LinkTarget.Kind.PATH || kind == LinkTarget.Kind.APP);
            if (form.isShowing()) SwingUtilities.getWindowAncestor(form).pack();
        };
        automatic = true;
        refreshTypes((String) type.getSelectedItem());
        updateFields.run();
        type.addActionListener(e -> {
            if (updating) return;
            automatic = false;
            String selected = (String) type.getSelectedItem();
            if (!"APP".equals(selected)) arguments.clear();
            else if (commandConversion != null) {
                ApplicationTarget converted = commandConversion;
                updating = true;
                try {
                    target.setText(converted.value);
                } finally {
                    updating = false;
                }
                converted.arguments.forEach(arguments::addElement);
            }
            refreshTypes(selected);
            updateFields.run();
        });
        ((AbstractDocument) target.getDocument()).setDocumentFilter(new TargetPaste());
        target.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent event) { targetChanged(); }
            public void removeUpdate(DocumentEvent event) { targetChanged(); }
            public void changedUpdate(DocumentEvent event) { targetChanged(); }
        });
        while (JOptionPane.showConfirmDialog(parent, form, old == null ? "Add Link" : "Edit Link",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            boolean executable = "APP".equals(type.getSelectedItem());
            try {
                String value = target.getText();
                if (old == null && executable) {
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
