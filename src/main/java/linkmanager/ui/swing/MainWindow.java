package linkmanager.ui.swing;

import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;
import javax.swing.DropMode;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import linkmanager.application.port.FileDialogs;
import linkmanager.application.session.SessionEditCommands;
import linkmanager.application.session.SessionEditor;
import linkmanager.application.session.SessionLifecycle.Action;
import linkmanager.application.session.SessionLifecycle.Decision;
import linkmanager.application.session.SessionLifecycle;
import linkmanager.application.session.SessionManager;
import linkmanager.model.Tab;

/** Displays the session, its menu commands, and the read-only notification pane. */
public final class MainWindow extends JFrame {
    private final NotificationPane notifications;
    private final java.util.function.Function<java.awt.Window, FileDialogs> fileDialogs;
    private SessionEditor editor;
    private final JMenu edit = new JMenu("Edit");
    private final JTabbedPane tabs = new JTabbedPane();
    private final List<JList<SessionRow>> linkLists = new ArrayList<>();
    private final SessionMenuBuilder menus = new SessionMenuBuilder(this, tabs);
    private List<Tab> displayed;
    private final javax.swing.JButton run = new javax.swing.JButton("Run");
    private final linkmanager.application.launch.BatchLauncher launcher;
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
     * @param fileDialogs binds a picker to this window on the EDT
     * @param manager owned startup session, released when the window exits
     * @param platform worker-side launcher owned by this window
     */
    public MainWindow(SessionManager manager, java.util.function.Function<java.awt.Window, FileDialogs> fileDialogs,
            linkmanager.application.port.TargetLauncher platform) {
        super("Link Manager");
        this.manager = manager;
        this.fileDialogs = fileDialogs;
        Path session = manager.path();
        this.editor = manager.editor();
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                request(Action.EXIT);
            }
        });

        notifications = new NotificationPane("Startup session: " + session);
        launcher = new linkmanager.application.launch.BatchLauncher(platform, notifications, javax.swing.SwingUtilities::invokeLater);
        launcher.activate(editor.revision().generation);
        manager.onNotification(message -> {
            SessionEditor origin = manager.editor();
            javax.swing.SwingUtilities.invokeLater(() -> {
                if (origin == manager.editor() && origin != null) {
                    notifyUser(message);
                }
            });
        });
        tabs.putClientProperty("html.disable", Boolean.TRUE);
        rebuildTabs();
        setJMenuBar(menus.createMenuBar(edit));
        tabs.addChangeListener(event -> {
            consecutive = false;
            refreshEditMenu();
        });
        tabs.addMouseListener(new InlineRenameEditor(tabs, () -> editor));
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
                SessionEditCommands edits = editor.commands(tabs.getSelectedIndex());
                append.addActionListener(e -> {
                    if (!switching && origin == editor && edits.addTab(tabs.getTabCount())) {
                        tabs.setSelectedIndex(tabs.getTabCount() - 1);
                    }
                });
                popup.add(append);
                popup.show(tabs, event.getX(), event.getY());
            } else {
                menus.createTabMenu(editor.tabs().get(index)).show(tabs, event.getX(), event.getY());
            }
        }));

        delete.addActionListener(e -> menus.invokeList("Delete Selected Links"));
        javax.swing.JPanel bottom = new javax.swing.JPanel(new java.awt.BorderLayout());
        bottom.add(notifications);
        javax.swing.JPanel actions = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.TRAILING, 8, 5));
        run.addActionListener(e -> runSelected());
        actions.add(run);
        actions.add(delete);
        bottom.add(actions, java.awt.BorderLayout.NORTH);
        JSplitPane panes = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tabs, bottom);
        panes.setResizeWeight(1.0);
        panes.setPreferredSize(new Dimension(800, 520));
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
        SessionRowRenderer renderer = new SessionRowRenderer();
        for (Tab tab : editor.tabs()) {
            int index = linkLists.size();
            JList<SessionRow> links = new JList<>(SessionRow.rows(tab));
            links.setTransferHandler(new SessionTransferHandler(links, editor, index,
                    this::notifyUser));
            links.addMouseListener(new InlineRenameEditor(tabs, () -> editor));
            links.addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusLost(java.awt.event.FocusEvent event) { consecutive = false; }
                @Override public void focusGained(java.awt.event.FocusEvent event) { refreshEditMenu(); }
            });
            bind(links, "ctrl A", "Select All");
            bind(links, "S", "Add Section");
            bind(links, "ctrl G", "Add Section");
            bind(links, "ctrl L", "Add Link");
            bind(links, "R", "Run Selected Links");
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
                    menus.createListMenu(event, links, editor.tabs().get(index), tabs.getTabCount() > 1)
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

    /** Read only the active projection, in ascending visible row order. */
    void runSelected() {
        if (switching || editor == null) return;
        java.util.List<linkmanager.model.Link> selected = new java.util.ArrayList<>();
        for (SessionRow row : listAt(tabs.getSelectedIndex()).getSelectedValuesList()) {
            if (row.link != null) selected.add(row.link);
        }
        launcher.run(selected);
    }

    @Override public void dispose() {
        launcher.close();
        super.dispose();
    }

    private void refreshEditMenu() {
        if (refreshing || switching) return;
        int index = tabs.getSelectedIndex();
        if (index >= 0 && index < editor.tabs().size()) {
            JList<SessionRow> current = linkLists.get(index);
            run.setEnabled(current.getSelectedValuesList().stream().anyMatch(row -> row.link != null));
            delete.setEnabled(!current.isSelectionEmpty() && current.getSelectedValue().link != null);
            menus.populateEditMenu(edit, editor.tabs().get(index), linkLists.get(index), tabs.getTabCount() > 1);
        }
    }

    /** Updates only changed tab projections, keeping the active drag source alive. */
    private void refreshSession(String message) {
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
        notifyUser(message + (editor.hasPendingChanges() ? ". Press Ctrl+S to save." : ". Saved session restored."));
    }

    private boolean historyBlocked() {
        return switching || (getFocusOwner() instanceof javax.swing.text.JTextComponent
                && ((javax.swing.text.JTextComponent) getFocusOwner()).isEditable());
    }

    void redo() {
        if (historyBlocked() || !editor.canRedo()) return;
        consecutive = false;
        editor.redo();
    }

    void undo(boolean all) {
        if (historyBlocked() || !editor.canUndo()) return;
        consecutive = false;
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
    void request(Action action) {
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
        SessionPrompts dialogs = new SessionPrompts(
                this, manager.path().getParent(), fileDialogs.apply(this));
        if (switching) {
            edit.setEnabled(false);
            run.setEnabled(false);
            delete.setEnabled(false);
            setEnabled(false);
            linkLists.forEach(list -> list.setEnabled(false));
        }
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() throws Exception {
                return SessionLifecycle.run(manager, action, revision, decision, dialogs,
                        message -> javax.swing.SwingUtilities.invokeLater(() -> notifyUser(message)));
            }

            @Override
            protected void done() {
                try {
                    if (!get()) {
                        notifyUser("Canceled.");
                    }
                } catch (ExecutionException failure) {
                    Throwable cause = failure.getCause();
                    String reason = cause.getMessage() == null ? cause.toString() : cause.getMessage();
                    notifyUser(reason);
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
            launcher.activate(editor.revision().generation);
            editor.onChange(this::refreshSession);
            rebuildTabs();
            tabs.setSelectedIndex(0);
            notifyUser("Active session: " + manager.path());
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

    private void bind(JList<?> list, String key, String label) {
        list.getInputMap().put(KeyStroke.getKeyStroke(key), label);
        list.getActionMap().put(label, new javax.swing.AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) {
                menus.invokeList(label);
            }
        });
    }

    /** Dispatch through the same menu actions, overriding Swing's mixed Ctrl+A selection. */

    void selectAll(SessionRow row) {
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

    SessionEditor currentEditor() { return editor; }
    boolean isSwitching() { return switching; }
    void resetSelectionCycle() { consecutive = false; }

    /** Show each new message while retaining the full scrollback. */
    void notifyUser(String message) {
        notifications.publish(message);
    }
    JList<SessionRow> listAt(int index) { return linkLists.get(index); }
}
