package linkmanager.ui.swing;

import java.awt.event.MouseEvent;
import java.util.Collections;
import java.util.List;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JTabbedPane;
import javax.swing.KeyStroke;
import linkmanager.model.Tab;
import linkmanager.application.session.SessionLifecycle.Action;
import linkmanager.application.session.SessionEditor;
import linkmanager.application.session.SessionEditCommands;

/** Builds the menu bar, context menus and keyboard commands for a session window. */
final class SessionMenuBuilder {
    private final MainWindow window;
    private final JTabbedPane tabs;

    SessionMenuBuilder(MainWindow window, JTabbedPane tabs) {
        this.window = window;
        this.tabs = tabs;
    }

    /** Connect a menu label and optional accelerator to a window command. */
    private JMenuItem action(String label, String shortcut, Runnable command) {
        JMenuItem item = new JMenuItem(label);
        item.setAccelerator(KeyStroke.getKeyStroke(shortcut));
        item.addActionListener(event -> command.run());
        return item;
    }

    /** Include the pending command description when history is available. */
    private JMenuItem historyItem(String verb, String description, String shortcut, Runnable command) {
        String label = verb;
        if (description != null) {
            label += " \"" + description.replaceAll("\\s+", " ") + "\"";
        }
        // Keep long names from pushing the accelerator off screen.
        int limit = 60;
        boolean shorten = label.codePointCount(0, label.length()) > limit;
        String text = shorten ? label.substring(0, label.offsetByCodePoints(0, limit - 2)) + "\u2026\"" : label;
        JMenuItem item = action(text, shortcut, command);
        item.setEnabled(description != null);
        if (shorten) item.setToolTipText(label);
        return item;
    }

    /** Assemble the top-level menus around the window's reusable Edit menu. */
    JMenuBar createMenuBar(JMenu edit) {
        JMenu file = new JMenu("File");
        file.add(action("New", "ctrl N", () -> window.request(Action.NEW)));
        file.add(action("Open", "ctrl O", () -> window.request(Action.OPEN)));
        file.addSeparator();
        file.add(action("Save", "ctrl S", () -> window.request(Action.SAVE)));
        file.addSeparator();
        file.add(action("Exit", "alt F4", () -> window.request(Action.EXIT)));

        JMenuBar bar = new JMenuBar();
        bar.add(file);
        bar.add(edit);
        bar.add(window.viewMenu());
        bar.add(new HelpMenu(window));
        return bar;
    }

    /** Rebuilds Edit using the active tab and its selection, regardless of pane focus. */
    void populateEditMenu(JMenu edit, Tab tab, JList<SessionRow> links, boolean hasOtherTab, long linkCount) {
        edit.removeAll();
        SessionEditor editor = window.currentEditor();
        edit.add(historyItem("Undo", editor.undoDescription(), "ctrl Z", () -> window.undo(false)));
        edit.add(historyItem("Redo", editor.redoDescription(), "ctrl Y", window::redo));
        edit.add(action("Undo All", "ctrl R", () -> window.undo(true))).setEnabled(editor.canUndo());
        edit.addSeparator();
        if (linkCount > 0) edit.add(runItem(links, linkCount));
        if (tabs.isFocusOwner()) {
            edit.add(menuItem("Select All", null, tab, null, Collections.emptyList()));
            edit.addSeparator();
            tabItems(edit.getPopupMenu(), tab);
            addCreationItems(edit.getPopupMenu(), tab, null, Collections.emptyList(), links);
            if (linkCount > 0) addLinkDelete(edit, tab, links);
            return;
        }

        int index = links.getLeadSelectionIndex();
        if (!links.isSelectedIndex(index)) {
            index = links.getSelectedIndex();
        }
        SessionRow row = index >= 0 ? links.getModel().getElementAt(index) : null;
        List<SessionRow> selection = applicableSelection(links, index);
        addListMenuItems(edit.getPopupMenu(), tab, row, selection, hasOtherTab, links);
        if (linkCount > 0 && row != null && row.link == null) addLinkDelete(edit, tab, links);
    }

    /** Add the delete action for the active list selection. */
    private void addLinkDelete(JMenu edit, Tab tab, JList<SessionRow> links) {
        List<SessionRow> selected = links.getSelectedValuesList();
        selected.removeIf(row -> row.link == null);
        edit.addSeparator();
        edit.add(deleteItem(links, tab, selected.get(0), selected));
    }

    /** Build a popup for the tab under the pointer. */
    JPopupMenu createTabMenu(Tab tab) {
        JPopupMenu menu = new JPopupMenu();
        tabItems(menu, tab);
        return menu;
    }

    /** Populate commands using the captured tab as their destination. */
    private void tabItems(JPopupMenu menu, Tab tab) {
        menu.add(menuItem("Rename Tab", null, tab, null, Collections.emptyList()));
        menu.add(menuItem("Add Tab", null, tab, null, Collections.emptyList()));
        menu.addSeparator();
        menu.add(menuItem("Delete All Sections and Links", null, tab, null, Collections.emptyList()));
        menu.add(menuItem(new ListShortcutMenuItem("Delete Tab", tabs), "DELETE", tab, null, Collections.emptyList()));
        JMenu sort = new JMenu("Sort");
        javax.swing.ButtonGroup modes = new javax.swing.ButtonGroup();
        for (String label : new String[]{"Custom", "Name", "Type", "Target"}) {
            String mode = label.toUpperCase(java.util.Locale.ROOT);
            javax.swing.JRadioButtonMenuItem option = new javax.swing.JRadioButtonMenuItem(label, mode.equals(tab.sort.isEmpty() ? "CUSTOM" : tab.sort));
            modes.add(option);
            SessionEditor origin = window.currentEditor();
            SessionEditor.Revision revision = origin.revision();
            option.addActionListener(e -> {
                if (!window.isSwitching() && origin == window.currentEditor() && revision == origin.revision()) {
                    window.resetSelectionCycle();
                    origin.commands(SessionEditCommands.indexOf(origin.tabs(), tab)).sort(mode);
                }
            });
            sort.add(option);
        }
        menu.add(sort);
    }

    /** Selects the clicked row if needed and offers commands for its same-kind selection. */
    JPopupMenu createListMenu(MouseEvent event, JList<SessionRow> list, Tab tab, boolean hasOtherTab) {
        int index = list.locationToIndex(event.getPoint());
        if (index >= 0 && !list.getCellBounds(index, index).contains(event.getPoint())) {
            index = -1;
        }
        if (index < 0) list.clearSelection();
        if (index >= 0 && !list.isSelectedIndex(index)) {
            list.setSelectedIndex(index);
        }
        SessionRow row = index >= 0 ? list.getModel().getElementAt(index) : null;
        JPopupMenu menu = new JPopupMenu();
        addListMenuItems(menu, tab, row, applicableSelection(list, index), hasOtherTab, null);
        return menu;
    }

    /** Keeps only rows of the same kind as the clicked or focused row. */
    private List<SessionRow> applicableSelection(JList<SessionRow> list, int index) {
        if (!list.isSelectedIndex(index)) {
            return Collections.emptyList();
        }
        SessionRow row = list.getModel().getElementAt(index);
        List<SessionRow> selection = list.getSelectedValuesList();
        selection.removeIf(selected -> (selected.link == null) != (row.link == null));
        return selection;
    }

    /** Shares link-list commands between Edit and the popup. A null focus list denotes the popup. */
    private void addListMenuItems(JPopupMenu menu, Tab tab, SessionRow row, List<SessionRow> selection,
            boolean hasOtherTab, JList<SessionRow> focusList) {
        boolean hasSelection = tab != null && row != null && !selection.isEmpty();
        if (hasSelection) {
            JMenuItem section = menuItem("Select Links in Section", null, tab, row, selection);
            section.setEnabled(!row.section.links.isEmpty());
            menu.add(section);
        }
        menu.add(menuItem("Select All", null, tab, row, selection));
        if (hasSelection) {
            if (row.link == null) {
                menu.add(menuItem("Rename Section", null, tab, row, Collections.singletonList(row)));
            } else {
                if (focusList == null) menu.add(runItem(null, selection.size()));
                if (selection.size() == 1) {
                    menu.add(menuItem("Edit Link", null, tab, row, selection));
                }
                if (hasOtherTab) {
                    menu.add(menuItem("Move to Tab", null, tab, row, selection));
                }
            }
        }
        if (focusList != null) {
            menu.addSeparator();
            tabItems(menu, tab);
        }
        if (menu.getComponentCount() > 0) menu.addSeparator();
        addCreationItems(menu, tab, row, selection, focusList);
        if (hasSelection && (row.link != null || focusList == null)) {
            menu.addSeparator();
        }
        if (hasSelection && row.link != null) {
            menu.add(deleteItem(focusList, tab, row, selection));
        } else if (hasSelection && focusList == null) {
            menu.add(menuItem("Delete Section and Merge", "shift DELETE", tab, row, selection));
            menu.add(menuItem("Delete Section and Links", "DELETE", tab, row, selection));
        }
    }

    /** Offer creation commands at the current insertion anchor. */
    private void addCreationItems(JPopupMenu menu, Tab tab, SessionRow row, List<SessionRow> selection,
            JList<SessionRow> focusList) {
        menu.add(menuItem(new ListShortcutMenuItem("Add Link", focusList), "ctrl L", tab, row, selection));
        menu.add(menuItem(new ListShortcutMenuItem("Add Section", focusList), "ctrl G", tab, row, selection));
    }

    /** Create a command item bound to the supplied tab and selection. */
    private JMenuItem menuItem(String command, String shortcut, Tab tab, SessionRow row,
            List<SessionRow> selection) {
        return menuItem(new JMenuItem(command), shortcut, tab, row, selection);
    }

    /** Configure a supplied item so shortcut and mouse activation share the same command context. */
    private JMenuItem menuItem(JMenuItem item, String shortcut, Tab tab, SessionRow row,
            List<SessionRow> selection) {
        if (shortcut != null) {
            item.setAccelerator(KeyStroke.getKeyStroke(shortcut));
        }
        if (tab == null) {
            item.addActionListener(e -> window.notifyUser(item.getText()));
            return item;
        }
        SessionEditor origin = window.currentEditor();
        SessionEditor.Revision revision = origin.revision();
        item.addActionListener(event -> {
            if (window.isSwitching() || window.currentEditor() != origin || origin.revision() != revision) return;
            if ("Select All".equals(item.getText())) {
                window.selectRange(row, MainWindow.Range.TAB, false);
            } else if ("Select Links in Section".equals(item.getText())) {
                window.selectRange(row, MainWindow.Range.LINKS, false);
            } else {
                window.resetSelectionCycle();
                new SessionEditingController(tabs, origin, tab, row, selection).run(event.getActionCommand());
            }
        });
        return item;
    }

    /** Choose singular or plural wording from the number of affected links. */
    static String linkLabel(String verb, long count) {
        return verb + (count == 1 ? " Link" : " Links");
    }

    /** Bind deletion to the captured selection and its list context. */
    private JMenuItem deleteItem(JList<SessionRow> list, Tab tab, SessionRow row, List<SessionRow> selection) {
        JMenuItem delete = new ListShortcutMenuItem(linkLabel("Delete", selection.size()), list);
        delete.setActionCommand("Delete Selected Links");
        return menuItem(delete, "DELETE", tab, row, selection);
    }

    /** Label the launch action with the number of eligible links. */
    private JMenuItem runItem(JList<SessionRow> list, long count) {
        JMenuItem item = new ListShortcutMenuItem(linkLabel("Run", count), list);
        item.setAccelerator(KeyStroke.getKeyStroke("R"));
        item.addActionListener(e -> window.runSelected());
        return item;
    }

    /** Resolve a keyboard command against the current list context at invocation time. */
    void invokeList(String label) {
        if ("Run Selected Links".equals(label)) {
            window.runSelected();
            return;
        }
        if (window.isSwitching()) return;
        int index = tabs.getSelectedIndex();
        JList<SessionRow> list = window.listAt(index);
        int lead = list.getLeadSelectionIndex();
        if (!list.isSelectedIndex(lead)) lead = list.getSelectedIndex();
        if ("Expand Selection".equals(label)) {
            if (lead >= 0) window.expandSelection(list.getModel().getElementAt(lead));
            return;
        }
        boolean sectionDelete = "Delete Section and Links".equals(label) || "Delete Section and Merge".equals(label);
        if ("Delete Selected Links".equals(label) || sectionDelete) {
            lead = -1;
            for (int selected : list.getSelectedIndices()) {
                if ((list.getModel().getElementAt(selected).link == null) == sectionDelete) {
                    lead = selected;
                    break;
                }
            }
            if (lead < 0) return;
        }
        SessionRow row = lead < 0 ? null : list.getModel().getElementAt(lead);
        JPopupMenu menu = new JPopupMenu();
        addListMenuItems(menu, window.currentEditor().tabs().get(index), row, applicableSelection(list, lead),
                tabs.getTabCount() > 1, null);
        for (java.awt.Component c : menu.getComponents()) {
            if (c instanceof JMenuItem && label.equals(((JMenuItem) c).getActionCommand())) {
                ((JMenuItem) c).doClick(0);
                return;
            }
        }
    }
}
