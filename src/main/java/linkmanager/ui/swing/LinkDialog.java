package linkmanager.ui.swing;

import java.util.*;
import javax.swing.*;
import linkmanager.application.session.SessionValidator;
import linkmanager.model.Link;
import linkmanager.model.target.ApplicationTarget;

/** Collects literal targets on the EDT. Each APP argument has its own editable row. */
final class LinkDialog {
    private final JTextField name = new JTextField(36);
    private final JTextArea target = new JTextArea(3, 36);
    private final JTextField directory = new JTextField();
    private final JComboBox<String> type = new JComboBox<>(new String[]{"PATH","WEB","APP","CMD"});
    private final DefaultListModel<String> arguments = new DefaultListModel<>();
    private final JList<String> list = new JList<>(arguments);

    private void browse(java.util.function.Consumer<String> field, int mode) {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileSelectionMode(mode);
        if (chooser.showOpenDialog(target) == JFileChooser.APPROVE_OPTION) {
            field.accept(chooser.getSelectedFile().getAbsolutePath());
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
        // Keep edits, including deliberately cleared fields, when switching back to a type.
        Map<String, String> drafts = new HashMap<>();
        drafts.put("PATH", "C:\\Program Files\\Example\\Example.txt");
        drafts.put("WEB", "https://www.google.com");
        drafts.put("APP", "C:\\Program Files\\Example\\Example.exe");
        drafts.put("CMD", "ping www.google.com");
        if (old == null) target.setText(drafts.get(type.getSelectedItem()));
        type.addItemListener(event -> {
            String kind = (String) event.getItem();
            if (event.getStateChange() == java.awt.event.ItemEvent.DESELECTED) {
                drafts.put(kind, target.getText());
            } else {
                target.setText(drafts.getOrDefault(kind, ""));
            }
        });
        name.setEditable(old == null);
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
        browse.addActionListener(e -> browse(target::setText, type.getSelectedIndex() == 2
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
        Runnable update = () -> {
            int i = type.getSelectedIndex();
            label.setText(new String[]{"File or folder","HTTP or HTTPS URL","Executable","Command text"}[i]);
            app.setVisible(i == 2);
            browse.setVisible(i == 0 || i == 2);
            if (form.isShowing()) SwingUtilities.getWindowAncestor(form).pack();
        };
        type.addActionListener(e -> update.run());
        update.run();
        while (JOptionPane.showConfirmDialog(parent, form, old == null ? "Add Link" : "Edit Link Target",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            boolean executable = type.getSelectedIndex() == 2;
            try {
                Link result = new Link(old == null ? UUID.randomUUID().toString() : old.id,
                        old == null ? name.getText() : old.name, (String) type.getSelectedItem(), target.getText(),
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
