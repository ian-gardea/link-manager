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
import linkmanager.application.session.SessionManager;

/** Displays the session, its menu commands, and the read-only notification pane. */
public final class MainWindow extends JFrame {
    private final JTextArea notifications;
    private SessionEditor editor;
    private final JMenu edit = new JMenu("Edit");
    private final JTabbedPane tabs = new JTabbedPane();
    private final List<JList<SessionRow>> linkLists = new ArrayList<>();
    private List<Tab> displayed;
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
        tabs.addChangeListener(event -> refreshEditMenu());
        editor.onChange(this::refreshSession);
        tabs.addMouseListener(new PopupListener(event -> {
            int index = tabs.indexAtLocation(event.getX(), event.getY());
            if (index >= 0) {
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
        setContentPane(panes);
        pack();
        setLocationRelativeTo(null);
    }

    /** Rebuilds controls when a command changes the number of tabs. */
    private void rebuildTabs() {
        int selected = tabs.getSelectedIndex();
        tabs.removeAll();
        linkLists.clear();
        displayed = editor.tabs();
        LinkCellRenderer renderer = new LinkCellRenderer();
        for (Tab tab : editor.tabs()) {
            int index = linkLists.size();
            JList<SessionRow> links = new JList<>(SessionRow.rows(tab));
            links.setTransferHandler(new LinkDragHandler(links, editor, index));
            links.setDropMode(DropMode.INSERT);
            links.setDragEnabled(true);
            links.addListSelectionListener(event -> {
                if (!event.getValueIsAdjusting()) {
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
        }
        tabs.setSelectedIndex(Math.max(0, Math.min(selected, tabs.getTabCount() - 1)));
        refreshEditMenu();
    }

    private void refreshEditMenu() {
        int index = tabs.getSelectedIndex();
        if (index >= 0 && index < editor.tabs().size()) {
            populateEditMenu(edit, editor.tabs().get(index), linkLists.get(index), tabs.getTabCount() > 1);
        }
    }

    /** Updates only changed tab projections, keeping the active drag source alive. */
    private void refreshSession() {
        if (tabs.getTabCount() != editor.tabs().size()) {
            rebuildTabs();
        } else {
            for (int i = 0; i < linkLists.size(); i++) {
                Tab tab = editor.tabs().get(i);
                if (displayed.get(i) != tab) {
                    tabs.setTitleAt(i, tab.name);
                    linkLists.get(i).setModel(SessionRow.rows(tab));
                }
            }
            displayed = editor.tabs();
        }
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
        edit.add(action("Undo", "ctrl Z", () -> undo(false)));
        edit.add(action("Undo All", "ctrl R", () -> undo(true)));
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
