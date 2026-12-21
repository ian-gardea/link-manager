package linkmanager.ui.swing;

import java.awt.Dimension;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.ExecutionException;
import java.util.List;
import javax.swing.border.TitledBorder;
import javax.swing.DropMode;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import linkmanager.model.Tab;
import linkmanager.application.session.SessionLifecycle;
import linkmanager.application.session.SessionLifecycle.Action;
import linkmanager.application.session.SessionLifecycle.Decision;
import linkmanager.application.session.SessionEditor;
import linkmanager.application.session.SessionEdits;
import linkmanager.application.session.SessionManager;

/** Displays the session, its menu commands, and the read-only notification pane. */
public final class MainWindow extends JFrame {
    private final JTextArea notifications;
    private SessionEditor editor;
    private final JMenu edit = new JMenu("Edit");
    private final JTabbedPane tabs = new JTabbedPane();
    private final List<JList<SessionRow>> linkLists = new ArrayList<>();
    private List<Tab> displayed;
    private final javax.swing.JButton delete = new javax.swing.JButton("Delete");
    private boolean refreshing;
    private boolean consecutive;
    private boolean busy;
    private boolean switching;
    private final SessionManager manager;

    /**
     * Builds and centers the initial window with the loaded session tabs.
     * Call on the Swing event dispatch thread. The caller controls when the window is shown.
     *
     * @param manager owned startup session, released when the window exits
     */
    public MainWindow(SessionManager manager) {
        super("Link Manager");
        this.manager = manager;
        Path session = manager.path();
        this.editor = manager.editor();
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                request(Action.EXIT);
            }
        });

        notifications = new JTextArea("Startup session: " + session, 5, 40);
        manager.onNotification(message -> {
            SessionEditor origin = manager.editor();
            javax.swing.SwingUtilities.invokeLater(() -> {
                if (origin == manager.editor() && origin != null) {
                    notifications.append("\n" + message);
                }
            });
        });
        tabs.putClientProperty("html.disable", Boolean.TRUE);
        rebuildTabs();
        setJMenuBar(createMenuBar());
        tabs.addChangeListener(event -> {
            consecutive = false;
            refreshEditMenu();
        });
        tabs.addMouseListener(new InlineRename(tabs, () -> editor));
        tabs.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent event) { refreshEditMenu(); }
        });
        editor.onChange(this::refreshSession);
        tabs.addMouseListener(new PopupListener(event -> {
            int index = tabs.indexAtLocation(event.getX(), event.getY());
            if (index < 0) {
                JPopupMenu popup = new JPopupMenu();
                JMenuItem append = new JMenuItem("Add Tab");
                SessionEditor origin = editor;
                SessionEdits edits =
                        new SessionEdits(editor, tabs.getSelectedIndex());
                append.addActionListener(e -> {
                    if (!switching && origin == editor && edits.addTab(tabs.getTabCount())) {
                        tabs.setSelectedIndex(tabs.getTabCount() - 1);
                    }
                });
                popup.add(append);
                popup.show(tabs, event.getX(), event.getY());
            } else {
                createTabMenu(editor.tabs().get(index)).show(tabs, event.getX(), event.getY());
            }
        }));

        notifications.setEditable(false);
        notifications.getAccessibleContext().setAccessibleName("Notifications");
        JScrollPane notificationPane = new JScrollPane(notifications);
        notificationPane.setBorder(new TitledBorder("Notifications"));

        JSplitPane panes = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tabs, notificationPane);
        panes.setResizeWeight(1.0);
        panes.setPreferredSize(new Dimension(800, 520));
        delete.addActionListener(e -> invokeList("Delete Selected Links"));
        javax.swing.JPanel bottom = new javax.swing.JPanel(new java.awt.BorderLayout());
        bottom.add(notificationPane);
        bottom.add(delete, java.awt.BorderLayout.EAST);
        panes.setBottomComponent(bottom);
        setContentPane(panes);
        pack();
        setLocationRelativeTo(null);
    }

    /** Rebuilds controls when a command changes the number of tabs. */
    private void rebuildTabs() {
        int selected = tabs.getSelectedIndex();
        refreshing = true;
        String active = selected < 0 ? null : displayed.get(selected).id;
        tabs.removeAll();
        linkLists.clear();
        displayed = editor.tabs();
        LinkCellRenderer renderer = new LinkCellRenderer();
        for (Tab tab : editor.tabs()) {
            int index = linkLists.size();
            JList<SessionRow> links = new JList<>(SessionRow.rows(tab));
            links.setTransferHandler(new LinkDragHandler(links, editor, index,
                    message -> notifications.append("\n" + message)));
            links.addMouseListener(new InlineRename(tabs, () -> editor));
            links.addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusLost(java.awt.event.FocusEvent event) { consecutive = false; }
                @Override public void focusGained(java.awt.event.FocusEvent event) { refreshEditMenu(); }
            });
            bind(links, "ctrl A", "Select All");
            bind(links, "S", "Add Section");
            bind(links, "ctrl G", "Add Section");
            bind(links, "ctrl L", "Add Link");
            bind(links, "DELETE", "Delete Selected Links");
            links.setDropMode(DropMode.INSERT);
            links.setDragEnabled(true);
            links.addListSelectionListener(event -> {
                if (!refreshing && !event.getValueIsAdjusting()) {
                    consecutive = false;
                    int lead = links.getLeadSelectionIndex();
                    if (lead >= 0 && links.isSelectedIndex(lead)) {
                        boolean header = links.getModel().getElementAt(lead).link == null;
                        refreshing = true;
                        int anchor = links.getAnchorSelectionIndex();
                        for (int i : links.getSelectedIndices()) {
                            if ((links.getModel().getElementAt(i).link == null) != header) {
                                links.removeSelectionInterval(i, i);
                            }
                        }
                        links.getSelectionModel().setAnchorSelectionIndex(links.isSelectedIndex(anchor) ? anchor : lead);
                        ((javax.swing.DefaultListSelectionModel) links.getSelectionModel()).moveLeadSelectionIndex(lead);
                        refreshing = false;
                    }
                    refreshEditMenu();
                }
            });
            linkLists.add(links);
            JScrollPane linkPane = new JScrollPane(links);
            links.setCellRenderer(renderer);
            links.getAccessibleContext().setAccessibleName("Links");
            links.addMouseListener(new PopupListener(event -> {
                if (tabs.getSelectedComponent() == linkPane) {
                    createListMenu(event, links, editor.tabs().get(index), tabs.getTabCount() > 1)
                            .show(links, event.getX(), event.getY());
                }
            }));
            tabs.addTab(tab.name, linkPane);
            if (!tab.id.isEmpty() && tab.id.equals(active)) selected = index;
        }
        refreshing = false;
        tabs.setSelectedIndex(Math.max(0, Math.min(selected, tabs.getTabCount() - 1)));
        refreshEditMenu();
    }

    private void refreshEditMenu() {
        if (refreshing || switching) return;
        int index = tabs.getSelectedIndex();
        if (index >= 0 && index < editor.tabs().size()) {
            JList<SessionRow> current = linkLists.get(index);
            delete.setEnabled(!current.isSelectionEmpty() && current.getSelectedValue().link != null);
            populateEditMenu(edit, editor.tabs().get(index), linkLists.get(index), tabs.getTabCount() > 1);
        }
    }

    /** Updates only changed tab projections, keeping the active drag source alive. */
    private void refreshSession() {
        consecutive = false;
        refreshing = true;
        if (tabs.getTabCount() != editor.tabs().size()) {
            rebuildTabs();
        } else {
            for (int i = 0; i < linkLists.size(); i++) {
                Tab tab = editor.tabs().get(i);
                if (displayed.get(i) != tab) {
                    tabs.setTitleAt(i, tab.name);
                    JList<SessionRow> list = linkLists.get(i);
                    java.util.Set<String> ids = new java.util.HashSet<>();
                    java.util.Set<Object> anonymous = Collections.newSetFromMap(new java.util.IdentityHashMap<>());
                    for (SessionRow r : list.getSelectedValuesList()) {
                        if (r.id().isEmpty()) anonymous.add(r.item());
                        else ids.add(r.id());
                    }
                    list.setModel(SessionRow.rows(tab));
                    for (int j = 0; j < list.getModel().getSize(); j++) {
                        SessionRow candidate = list.getModel().getElementAt(j);
                        if (ids.contains(candidate.id()) || anonymous.contains(candidate.item())) {
                            list.addSelectionInterval(j,j);
                        }
                    }
                }
            }
            displayed = editor.tabs();
        }
        refreshing = false;
        refreshEditMenu();
        notifications.append(editor.hasPendingChanges() ? "\nSession changed. Press Ctrl+S to save."
                : "\nSaved session restored.");
    }

    private JMenuItem action(String label, String shortcut, Runnable command) {
        JMenuItem item = new JMenuItem(label);
        item.setAccelerator(KeyStroke.getKeyStroke(shortcut));
        item.addActionListener(event -> command.run());
        return item;
    }

    /** Restores an earlier immutable tab snapshot without writing to disk. */
    private void undo(boolean all) {
        consecutive = false;
        if (getFocusOwner() instanceof javax.swing.text.JTextComponent
                && ((javax.swing.text.JTextComponent) getFocusOwner()).isEditable()) return;
        if (!editor.canUndo() || switching) {
            return;
        }
        if (all && JOptionPane.showConfirmDialog(this, "Restore the session from when the session opened?",
                "Undo All", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
            return;
        }
        if (all) {
            editor.undoAll();
        } else {
            editor.undo();
        }
    }

    /** Ask on the EDT. Closing the prompt never authorizes a write or discard. */
    private Decision decide(Action action) {
        if (!editor.hasPendingChanges()) {
            return Decision.CLEAN;
        }
        boolean save = action == Action.SAVE;
        String[] choices = save ? new String[]{"Save", "Cancel"} : new String[]{"Save", "Discard", "Cancel"};
        int answer = JOptionPane.showOptionDialog(this, "Save changes to " + manager.path() + "?",
                "Link Manager", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, choices, choices[0]);
        if (answer == 0) {
            return Decision.SAVE;
        }
        return !save && answer == 1 ? Decision.DISCARD : Decision.CANCEL;
    }

    /** One gate for menu accelerators and window closing, including nested modal event loops. */
    private void request(Action action) {
        if (busy) {
            return;
        }
        consecutive = false;
        busy = true;
        SessionEditor.Revision revision = editor.revision();
        Decision decision = decide(action);
        if (decision == Decision.CANCEL) {
            busy = false;
            return;
        }
        switching = action != Action.SAVE;
        linkmanager.LinkManagerApp.Dialogs dialogs = new linkmanager.LinkManagerApp.Dialogs(
                this, manager.path().getParent());
        if (switching) {
            edit.setEnabled(false);
            delete.setEnabled(false);
            setEnabled(false);
            linkLists.forEach(list -> list.setEnabled(false));
        }
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() throws Exception {
                return SessionLifecycle.run(manager, action, revision, decision, dialogs,
                        message -> javax.swing.SwingUtilities.invokeLater(() -> notifications.append("\n" + message)));
            }

            @Override
            protected void done() {
                try {
                    if (!get()) {
                        notifications.append("\nCanceled.");
                    }
                } catch (ExecutionException failure) {
                    Throwable cause = failure.getCause();
                    String reason = cause.getMessage() == null ? cause.toString() : cause.getMessage();
                    notifications.append("\n" + reason);
                    JOptionPane.showMessageDialog(MainWindow.this, reason, "File command failed",
                            JOptionPane.ERROR_MESSAGE);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } finally {
                    finish();
                }
            }
        }.execute();
    }

    /** Rebind every session-specific component after the worker publishes a new editor. */
    private void finish() {
        if (editor != manager.editor()) {
            editor.detach();
            editor = manager.editor();
            if (editor == null) {
                dispose();
                return;
            }
            editor.onChange(this::refreshSession);
            rebuildTabs();
            tabs.setSelectedIndex(0);
            notifications.append("\nActive session: " + manager.path());
        }
        if (switching) {
            linkLists.forEach(list -> list.setEnabled(true));
            setEnabled(true);
            toFront();
            linkLists.get(tabs.getSelectedIndex()).requestFocusInWindow();
        }
        switching = false;
        edit.setEnabled(true);
        refreshEditMenu();
        busy = false;
    }

    private JMenuBar createMenuBar() {
        JMenu file = new JMenu("File");
        file.add(action("New", "ctrl N", () -> request(Action.NEW)));
        file.add(action("Open", "ctrl O", () -> request(Action.OPEN)));
        file.addSeparator();
        file.add(action("Save", "ctrl S", () -> request(Action.SAVE)));
        file.addSeparator();
        file.add(action("Exit", "alt F4", () -> request(Action.EXIT)));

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
        edit.add(action("Undo", "ctrl Z", () -> undo(false))).setEnabled(editor.canUndo());
        edit.add(action("Undo All", "ctrl R", () -> undo(true))).setEnabled(editor.canUndo());
        edit.addSeparator();
        if (tabs.isFocusOwner()) {
            tabItems(edit.getPopupMenu(), tab);
            addCreationItems(edit.getPopupMenu(), tab, null, Collections.emptyList(), links);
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
        tabItems(menu, tab);
        return menu;
    }

    private void tabItems(JPopupMenu menu, Tab tab) {
        menu.add(menuItem("Rename Tab", null, tab, null, Collections.emptyList()));
        menu.add(menuItem("Add Tab", null, tab, null, Collections.emptyList()));
        menu.addSeparator();
        menu.add(menuItem("Delete All Sections and Links", null, tab, null, Collections.emptyList()));
        menu.add(menuItem("Delete Tab", null, tab, null, Collections.emptyList()));
        JMenu sort = new JMenu("Sort");
        javax.swing.ButtonGroup modes = new javax.swing.ButtonGroup();
        for (String label : new String[]{"Custom", "Name", "Type"}) {
            String mode = label.toUpperCase(java.util.Locale.ROOT);
            javax.swing.JRadioButtonMenuItem option = new javax.swing.JRadioButtonMenuItem(label, mode.equals(tab.sort.isEmpty() ? "CUSTOM" : tab.sort));
            modes.add(option);
            SessionEditor origin = editor;
            SessionEditor.Revision revision = origin.revision();
            option.addActionListener(e -> {
                if (!switching && origin == editor && revision == editor.revision()) {
                    consecutive = false;
                    new SessionEdits(editor, SessionEdits.indexOf(editor.tabs(), tab)).sort(mode);
                }
            });
            sort.add(option);
        }
        menu.add(sort);
    }

    /** Selects the clicked row if needed and offers commands for its same-kind selection. */
    private JPopupMenu createListMenu(MouseEvent event, JList<SessionRow> list, Tab tab, boolean hasOtherTab) {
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
            menu.addSeparator();
            tabItems(menu, tab);
        }
        if (menu.getComponentCount() > 0) menu.addSeparator();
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
        menu.add(menuItem(new ListShortcutMenuItem("Add Link", focusList), "ctrl L", tab, row, selection));
        menu.add(menuItem(new ListShortcutMenuItem("Add Section", focusList), "ctrl G", tab, row, selection));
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
        if (tab == null || item.getText().startsWith("Run")) {
            if (tab == null) item.addActionListener(e -> notifications.append("\n" + item.getText()));
            else item.setEnabled(false);
            return item;
        }
        SessionEditor origin = editor;
        SessionEditor.Revision revision = editor.revision();
        item.addActionListener(event -> {
            if (switching || editor != origin || editor.revision() != revision) return;
            if ("Select All".equals(item.getText())) selectAll(row);
            else {
                consecutive = false;
                new EditingController(tabs, editor, tab, row, selection).run(item.getText());
            }
        });
        return item;
    }

    private void bind(JList<?> list, String key, String label) {
        list.getInputMap().put(KeyStroke.getKeyStroke(key), label);
        list.getActionMap().put(label, new javax.swing.AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) {
                invokeList(label);
            }
        });
    }

    /** Dispatch through the same menu actions, overriding Swing's mixed Ctrl+A selection. */
    private void invokeList(String label) {
        if (switching) return;
        int index = tabs.getSelectedIndex();
        JList<SessionRow> list = linkLists.get(index);
        int lead = list.getLeadSelectionIndex();
        if (!list.isSelectedIndex(lead)) lead = list.getSelectedIndex();
        SessionRow row = lead < 0 ? null : list.getModel().getElementAt(lead);
        JPopupMenu menu = new JPopupMenu();
        addListMenuItems(menu, editor.tabs().get(index), row, applicableSelection(list, lead),
                tabs.getTabCount() > 1, null);
        for (java.awt.Component c : menu.getComponents()) {
            if (c instanceof JMenuItem && label.equals(((JMenuItem) c).getText())) {
                ((JMenuItem) c).doClick(0);
                return;
            }
        }
    }

    private void selectAll(SessionRow row) {
        JList<SessionRow> list = linkLists.get(tabs.getSelectedIndex());
        boolean headers = consecutive || row.link == null;
        list.setValueIsAdjusting(true);
        list.clearSelection();
        for (int i = 0; i < list.getModel().getSize(); i++) {
            SessionRow candidate = list.getModel().getElementAt(i);
            if (headers ? candidate.link == null : candidate.link != null && candidate.section == row.section) {
                list.addSelectionInterval(i,i);
            }
        }
        list.setValueIsAdjusting(false);
        consecutive = !headers;
    }
}
