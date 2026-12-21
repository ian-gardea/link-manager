package linkmanager.ui.swing;

import java.util.*;
import java.util.List;
import java.util.stream.Collectors;
import javax.swing.*;
import linkmanager.application.session.*;
import linkmanager.model.*;

/** Coordinates prompts and commands against one captured selection on the EDT. */
final class EditingController {
    private final JTabbedPane tabs;
    private final SessionEditor editor;
    private final SessionEditor.Revision before;
    private final int index;
    private final Tab tab;
    private final SessionEdits edits;
    private final SessionRow row;
    private final List<SessionRow> selection;

    EditingController(JTabbedPane tabs, SessionEditor editor, Tab tab, SessionRow row, List<SessionRow> selection) {
        this.tabs = tabs;
        this.editor = editor;
        this.tab = tab;
        this.row = row;
        this.selection = selection;
        before = editor.revision();
        index = SessionEdits.indexOf(before.tabs, tab);
        edits = new SessionEdits(editor, index);
    }

    private boolean confirm(String message) {
        return JOptionPane.showConfirmDialog(tabs, message, "Confirm deletion",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION && before == editor.revision();
    }

    /** Use ordinal labels to disambiguate duplicate display names. */
    private void move(List<Link> links) {
        JComboBox<String> destinations = new JComboBox<>();
        List<Integer> indices = new ArrayList<>();
        for (int i = 0; i < before.tabs.size(); i++) {
            if (i == index) continue;
            indices.add(i);
            destinations.addItem((i + 1) + ". " + before.tabs.get(i).name);
        }
        JComboBox<String> sections = new JComboBox<>();
        Runnable refresh = () -> {
            sections.removeAllItems();
            sections.addItem("Tab end");
            for (Section s : before.tabs.get(indices.get(destinations.getSelectedIndex())).sections) {
                sections.addItem(sections.getItemCount() + ". " + s.name);
            }
        };
        destinations.addActionListener(e -> refresh.run());
        refresh.run();
        if (JOptionPane.showConfirmDialog(tabs, new Object[]{destinations, sections}, "Move to Tab",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
            int dest = indices.get(destinations.getSelectedIndex());
            int section = sections.getSelectedIndex() - 1;
            if (edits.move(links, dest, section < 0 ? null : before.tabs.get(dest).sections.get(section))) {
                tabs.setSelectedIndex(dest);
                JList<?> list = (JList<?>) ((JScrollPane) tabs.getSelectedComponent()).getViewport().getView();
                list.setValueIsAdjusting(true);
                list.clearSelection();
                for (int i = 0; i < list.getModel().getSize(); i++) {
                    if (links.contains(((SessionRow) list.getModel().getElementAt(i)).link)) list.addSelectionInterval(i,i);
                }
                list.setValueIsAdjusting(false);
                list.ensureIndexIsVisible(list.getSelectedIndex());
                list.requestFocusInWindow();
            }
        }
    }

    /** Keep the newly inserted row visible even under an active sort. */
    private void selectAdded(String id) {
        JList<?> list = (JList<?>) ((JScrollPane) tabs.getComponentAt(index)).getViewport().getView();
        for (int i = 0; i < list.getModel().getSize(); i++) {
            if (id.equals(((SessionRow) list.getModel().getElementAt(i)).id())) {
                list.setSelectedIndex(i);
                list.ensureIndexIsVisible(i);
                list.requestFocusInWindow();
                return;
            }
        }
    }

    /** Apply a validated name from either the inline field or the menu. */
    void rename(String value) {
        if (before != editor.revision()) return;
        SessionEdits.name(value);
        if (row == null) editor.renameTab(index, value);
        else if (row.link != null) editor.renameLink(index, row.section, row.link, value);
        else editor.editSection(index, row.section, s -> new Section(s.id, value, s.links));
    }

    /** Run a menu command. Modal cancellation and stale prompts leave history unchanged. */
    void run(String command) {
        if (before != editor.revision()) return;
        Object anchor = row == null ? null : row.item();
        List<Link> links = selection.stream().map(r -> r.link).collect(Collectors.toList());
        switch (command) {
            case "Add Tab":
                int gap = index + 1;
                if (edits.addTab(gap)) tabs.setSelectedIndex(gap);
                break;
            case "Delete Tab":
                if (tab.sections.stream().allMatch(s -> s.links.isEmpty())
                        || confirm("Delete this tab and its links?")) edits.deleteTab();
                break;
            case "Delete All Sections and Links":
                if (confirm("Clear all sections and links in this tab?")) edits.clear();
                break;
            case "Add Section":
            case "Rename Tab":
            case "Rename Link":
            case "Rename Section":
                String initial = command.equals("Add Section") ? "" : row == null ? tab.name
                        : row.link == null ? row.section.name : row.link.name;
                while (true) {
                    String value = JOptionPane.showInputDialog(tabs, command, initial);
                    if (value == null) return;
                    try {
                        if (command.equals("Add Section")) {
                            if (edits.addSection(anchor, value)) {
                                Set<String> existing = new HashSet<>();
                                tab.sections.forEach(s -> existing.add(s.id));
                                for (Section section : editor.tabs().get(index).sections) {
                                    if (!existing.contains(section.id)) selectAdded(section.id);
                                }
                            }
                        } else rename(value);
                        return;
                    } catch (IllegalArgumentException error) {
                        JOptionPane.showMessageDialog(tabs, error.getMessage());
                    }
                }
            case "Add Link":
                Link added = new LinkDialog().show(tabs, null);
                if (added != null && edits.insert(anchor, Collections.singletonList(added), null)) {
                    selectAdded(added.id);
                }
                break;
            case "Edit Link Target":
                Link changed = new LinkDialog().show(tabs, row.link);
                if (changed != null && changed != row.link && before == editor.revision()) {
                    editor.updateLinkTarget(index, row.section, row.link, changed.targetType, changed.target,
                            changed.arguments, changed.workingDirectory);
                }
                break;
            case "Delete Selected Links":
                if (confirm("Delete " + links.size() + " selected link(s)?")) editor.deleteLinks(index, links);
                break;
            case "Delete Section and Merge":
            case "Delete Section and Links":
                if (confirm(command + " (" + selection.size() + " selected)?")) {
                    edits.deleteSections(selection.stream().map(r -> r.section).collect(Collectors.toList()),
                            command.endsWith("Merge"));
                }
                break;
            case "Move to Tab": move(links); break;
            default: throw new IllegalArgumentException(command);
        }
    }
}
