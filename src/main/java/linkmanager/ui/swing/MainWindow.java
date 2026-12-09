package linkmanager.ui.swing;

import java.awt.Dimension;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.swing.DefaultListModel;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.border.TitledBorder;
import linkmanager.model.Link;
import linkmanager.model.Section;
import linkmanager.model.Tab;

/** Displays the session, its menu commands, and the read-only notification pane. */
public final class MainWindow extends JFrame {
    private final JTextArea notifications;

    /**
     * Builds and centers the initial window with the loaded session tabs.
     * Call on the Swing event dispatch thread. The caller controls when the window is shown.
     *
     * @param session the resolved startup session path shown in the notification pane
     * @param sessionTabs the ordered tabs and their contents loaded from the session
     */
    public MainWindow(Path session, List<Tab> sessionTabs) {
        super("Link Manager");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        notifications = new JTextArea("Startup session: " + session, 5, 40);
        JTabbedPane tabs = new JTabbedPane();
        List<JList<SessionRow>> linkLists = new ArrayList<>();
        tabs.putClientProperty("html.disable", Boolean.TRUE);
        LinkCellRenderer renderer = new LinkCellRenderer();
        for (Tab tab : sessionTabs) {
            DefaultListModel<SessionRow> rows = new DefaultListModel<>();
            for (Section section : tab.sections) {
                rows.addElement(new SessionRow(section, null));
                for (Link link : section.links) {
                    rows.addElement(new SessionRow(section, link));
                }
            }
            JList<SessionRow> links = new JList<>(rows);
            linkLists.add(links);
            JScrollPane linkPane = new JScrollPane(links);
            links.setCellRenderer(renderer);
            links.getAccessibleContext().setAccessibleName("Links");
            links.addMouseListener(new PopupListener(event -> {
                if (tabs.getSelectedComponent() == linkPane) {
                    createListMenu(event, links, tab, tabs.getTabCount() > 1)
                            .show(links, event.getX(), event.getY());
                }
            }));
            tabs.addTab(tab.name, linkPane);
        }
        tabs.addMouseListener(new PopupListener(event -> {
            int index = tabs.indexAtLocation(event.getX(), event.getY());
            if (index >= 0) {
                createTabMenu(sessionTabs.get(index)).show(tabs, event.getX(), event.getY());
            }
        }));
        setJMenuBar(createMenuBar(tabs, sessionTabs, linkLists));

        notifications.setEditable(false);
        notifications.getAccessibleContext().setAccessibleName("Notifications");
        JScrollPane notificationPane = new JScrollPane(notifications);
        notificationPane.setBorder(new TitledBorder("Notifications"));

        JSplitPane panes = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tabs, notificationPane);
        panes.setResizeWeight(1.0);
        panes.setPreferredSize(new Dimension(800, 520));
        setContentPane(panes);
        pack();
        setLocationRelativeTo(null);
    }

    private JMenuBar createMenuBar(JTabbedPane tabs, List<Tab> sessionTabs, List<JList<SessionRow>> linkLists) {
        JMenu file = new JMenu("File");
        file.add(menuItem("Open", "ctrl O", null, null, Collections.emptyList()));
        file.add(menuItem("New", "ctrl N", null, null, Collections.emptyList()));
        file.addSeparator();
        file.add(menuItem("Save", "ctrl S", null, null, Collections.emptyList()));
        file.addSeparator();
        file.add(menuItem("Exit", "alt F4", null, null, Collections.emptyList()));

        JMenu edit = new JMenu("Edit");
        Runnable refreshEdit = () -> {
            int index = tabs.getSelectedIndex();
            Tab tab = index >= 0 ? sessionTabs.get(index) : null;
            JList<SessionRow> links = index >= 0 ? linkLists.get(index) : null;
            populateEditMenu(edit, tab, links, tabs.getTabCount() > 1);
        };
        tabs.addChangeListener(event -> refreshEdit.run());
        for (JList<SessionRow> links : linkLists) {
            links.addListSelectionListener(event -> {
                if (!event.getValueIsAdjusting()) {
                    refreshEdit.run();
                }
            });
        }
        refreshEdit.run();

        JMenu help = new JMenu("Help");
        help.add(menuItem("About", null, null, null, Collections.emptyList()));
        help.add(menuItem("Instructions", null, null, null, Collections.emptyList()));

        JMenuBar bar = new JMenuBar();
        bar.add(file);
        bar.add(edit);
        bar.add(help);
        return bar;
    }

    /** Rebuilds Edit using the active tab and its selection, regardless of pane focus. */
    private void populateEditMenu(JMenu edit, Tab tab, JList<SessionRow> links, boolean hasOtherTab) {
        edit.removeAll();
        edit.add(menuItem("Undo", "ctrl Z", tab, null, Collections.emptyList()));
        edit.add(menuItem("Undo All", "ctrl R", tab, null, Collections.emptyList()));
        edit.addSeparator();
        if (links == null) {
            edit.add(menuItem("Add Tab", null, tab, null, Collections.emptyList()));
            return;
        }

        int index = links.getLeadSelectionIndex();
        if (!links.isSelectedIndex(index)) {
            index = links.getSelectedIndex();
        }
        SessionRow row = index >= 0 ? links.getModel().getElementAt(index) : null;
        List<SessionRow> selection = applicableSelection(links, index);
        addListMenuItems(edit.getPopupMenu(), tab, row, selection, hasOtherTab, links);
    }

    private JPopupMenu createTabMenu(Tab tab) {
        JPopupMenu menu = new JPopupMenu();
        menu.add(menuItem("Rename Tab", null, tab, null, Collections.emptyList()));
        menu.add(menuItem("Add Tab", null, tab, null, Collections.emptyList()));
        menu.addSeparator();
        menu.add(menuItem("Delete All Sections and Links", null, tab, null, Collections.emptyList()));
        return menu;
    }

    /** Selects the clicked row if needed and offers commands for its same-kind selection. */
    private JPopupMenu createListMenu(MouseEvent event, JList<SessionRow> list, Tab tab, boolean hasOtherTab) {
        int index = list.locationToIndex(event.getPoint());
        if (index >= 0 && !list.getCellBounds(index, index).contains(event.getPoint())) {
            index = -1;
        }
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
            menu.add(menuItem(new ListShortcutMenuItem("Select All", focusList), "ctrl A", tab, row, selection));
            if (row.link == null) {
                menu.add(menuItem("Rename Section", null, tab, row, Collections.singletonList(row)));
            } else {
                menu.add(menuItem(new ListShortcutMenuItem("Run Selected Links", focusList),
                        "R", tab, row, selection));
                if (selection.size() == 1) {
                    menu.add(menuItem("Rename Link", null, tab, row, selection));
                    menu.add(menuItem("Edit Link Target", null, tab, row, selection));
                }
                if (hasOtherTab) {
                    menu.add(menuItem("Move to Tab", null, tab, row, selection));
                }
            }
        }
        if (focusList != null) {
            menu.add(menuItem("Rename Tab", null, tab, null, Collections.emptyList()));
        }
        if (hasSelection || focusList != null) {
            menu.addSeparator();
        }
        if (focusList != null) {
            menu.add(menuItem("Add Tab", null, tab, null, Collections.emptyList()));
        }
        addCreationItems(menu, tab, row, selection, focusList);
        if (hasSelection && (row.link != null || focusList == null)) {
            menu.addSeparator();
        }
        if (hasSelection && row.link != null) {
            menu.add(menuItem(new ListShortcutMenuItem("Delete Selected Links", focusList),
                    "DELETE", tab, row, selection));
        } else if (hasSelection && focusList == null) {
            menu.add(menuItem("Delete Section and Merge", null, tab, row, selection));
            menu.add(menuItem("Delete Section and Links", null, tab, row, selection));
        }
    }

    private void addCreationItems(JPopupMenu menu, Tab tab, SessionRow row, List<SessionRow> selection,
            JList<SessionRow> focusList) {
        menu.add(menuItem("Add Link", null, tab, row, selection));
        menu.add(menuItem(new ListShortcutMenuItem("Add Section", focusList), "S", tab, row, selection));
    }

    private JMenuItem menuItem(String command, String shortcut, Tab tab, SessionRow row,
            List<SessionRow> selection) {
        return menuItem(new JMenuItem(command), shortcut, tab, row, selection);
    }

    private JMenuItem menuItem(JMenuItem item, String shortcut, Tab tab, SessionRow row,
            List<SessionRow> selection) {
        if (shortcut != null) {
            item.setAccelerator(KeyStroke.getKeyStroke(shortcut));
        }
        item.addActionListener(event -> previewCommand(item.getText(), tab, row, selection));
        return item;
    }

    /** Reports a menu click while carrying the clicked target and selection to the action hook. */
    private void previewCommand(String command, Tab tab, SessionRow row, List<SessionRow> selection) {
        String message = command;
        if (tab != null) {
            message += " · " + tab.name;
        }
        if (row != null) {
            message += " / " + (row.link == null ? row.section.name : row.link.name);
        }
        if (selection.size() > 1) {
            message += " (" + selection.size() + " selected)";
        }
        notifications.append("\n" + message);
        notifications.setCaretPosition(notifications.getDocument().getLength());
    }
}
