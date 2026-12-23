package linkmanager.ui.swing;

import java.util.*;
import java.util.List;
import java.util.stream.Collectors;
import javax.swing.*;
import linkmanager.application.session.*;
import linkmanager.application.launch.WindowsCommandLine;
import linkmanager.model.*;
import linkmanager.model.target.ApplicationTarget;
import linkmanager.model.target.CommandTarget;
import linkmanager.model.target.LinkTarget;

/** Coordinates prompts and commands against one captured selection on the EDT. */
final class SessionEditingController {
    private final JTabbedPane tabs;
    private final SessionEditor editor;
    /** A modal prompt can return after other events have changed the revision. */
    private final SessionEditor.Revision before;
    private final int index;
    private final Tab tab;
    private final SessionEditCommands edits;
    private final SessionRow row;
    private final List<SessionRow> selection;

    /** Freeze the command context before prompting so subsequent selection changes cannot redirect an edit. */
    SessionEditingController(JTabbedPane tabs, SessionEditor editor, Tab tab, SessionRow row, List<SessionRow> selection) {
        this.tabs = tabs;
        this.editor = editor;
        this.tab = tab;
        this.row = row;
        this.selection = selection;
        before = editor.revision();
        index = SessionEditCommands.indexOf(before.tabs, tab);
        edits = editor.commands(index);
    }

    /** Require an affirmative choice before proceeding with the displayed operation. */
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
                selectMoved(list, links);
                list.setValueIsAdjusting(false);
                list.ensureIndexIsVisible(list.getSelectedIndex());
                list.requestFocusInWindow();
            }
        }
    }

    /** Equal anonymous rows can represent separate launch targets. */
    static void selectMoved(JList<?> list, List<Link> links) {
        Set<String> keys = links.stream().map(link -> link.entryKey).collect(Collectors.toSet());
        for (int i = 0; i < list.getModel().getSize(); i++) {
            Link row = ((SessionRow) list.getModel().getElementAt(i)).link;
            if (row != null && keys.contains(row.entryKey)) list.addSelectionInterval(i, i);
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
        SessionValidator.name(value);
        if (row == null) edits.renameTab(value);
        else if (row.link != null) edits.renameLink(row.section, row.link, value);
        else edits.renameSection(row.section, value);
    }

    /** Replace target text while retaining the metadata associated with its current type. */
    void editTarget(String value) {
        if (before != editor.revision() || value.equals(row.targetText)) return;
        LinkTarget old = row.link.target;
        if (old.kind == LinkTarget.Kind.CMD) {
            applyTarget(new CommandTarget(value));
            return;
        }
        applyTarget(WindowsCommandLine.inferTarget(value, old instanceof ApplicationTarget ? (ApplicationTarget) old : null));
    }

    /** Prepare exactly the conversions that can be saved without editing the target. */
    static List<LinkTarget> availableTargets(LinkTarget old) {
        // A bare hostname can also pass Windows path validation.
        if (old.kind == LinkTarget.Kind.WEB && LinkTarget.infer(old.value) == LinkTarget.Kind.WEB) {
            return Collections.singletonList(old);
        }
        List<LinkTarget> choices = new ArrayList<>();
        for (LinkTarget.Kind kind : LinkTarget.Kind.values()) {
            if (kind == old.kind) {
                choices.add(old);
                continue;
            }
            if (kind == LinkTarget.Kind.CMD && LinkTarget.infer(old.value) != LinkTarget.Kind.APP) continue;
            try {
                LinkTarget candidate = kind == LinkTarget.Kind.APP && old.kind == LinkTarget.Kind.CMD
                        ? WindowsCommandLine.parse(old.value, null)
                        : LinkTarget.of(kind.name(), old.value, Collections.emptyList(), null);
                if (kind == LinkTarget.Kind.APP && LinkTarget.infer(candidate.value) != LinkTarget.Kind.APP) continue;
                SessionValidator.validateTarget(candidate);
                choices.add(candidate);
            } catch (IllegalArgumentException invalid) {
                // This conversion requires changing the value in Edit Link first.
            }
        }
        return choices;
    }

    /** Apply a type conversion chosen from the validated alternatives. */
    void editType(LinkTarget candidate) {
        if (before == editor.revision() && candidate.kind != row.link.target.kind) applyTarget(candidate);
    }

    /** Submit the replacement through the captured command context as one history step. */
    private void applyTarget(LinkTarget changed) {
        Link link = row.link;
        ApplicationTarget app = link.target instanceof ApplicationTarget ? (ApplicationTarget) link.target : null;
        if (app != null && changed.kind != LinkTarget.Kind.APP
                && (!app.arguments.isEmpty() || app.workingDirectory != null)) {
            SessionValidator.validate(link.revised(link.name, changed));
            String message = "Change to " + changed.kind + " and remove the application arguments and working directory?";
            if (JOptionPane.showConfirmDialog(tabs, message, "Change link type",
                    JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        }
        if (before == editor.revision()) edits.editLink(row.section, link, link.name, changed);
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
            case "Rename Section":
                String initial = command.equals("Add Section") ? "" : row == null ? tab.name
                        : row.section.name;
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
            case "Edit Link":
                Link changed = new LinkDialog().show(tabs, row.link);
                if (changed != null && changed != row.link && before == editor.revision()) {
                    edits.editLink(row.section, row.link, changed.name, changed.target);
                }
                break;
            case "Delete Selected Links":
                if (confirm("Delete " + links.size() + " selected link(s)?")) edits.deleteLinks(links);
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
