package linkmanager.ui.swing;

import linkmanager.application.port.WindowLayout;

import java.awt.Dimension;
import java.awt.event.MouseEvent;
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
import linkmanager.application.port.Diagnostics;
import linkmanager.application.port.LogSettings;
import linkmanager.application.port.Appearance;
import static linkmanager.application.port.LogSettings.Level.*;
import linkmanager.application.session.SessionEditCommands;
import linkmanager.application.session.SessionEditor;
import linkmanager.application.session.SessionLifecycle.Action;
import linkmanager.application.session.SessionLifecycle.Decision;
import linkmanager.application.session.SessionLifecycle;
import linkmanager.application.session.SessionManager;
import linkmanager.model.Tab;

/** Displays the session, its menu commands, and the read-only notification pane. */
public final class MainWindow extends JFrame {
    private static final long serialVersionUID = 1272537446432725489L;

    private final NotificationPane notifications;
    private final Diagnostics log;
    private final java.awt.Rectangle defaults;
    private javax.swing.JMenuItem settings;
    private Appearance appearance;
    private LogSettings logging;
    private boolean repair;
    private LogSettings.Writer preferences;
    private java.util.function.Consumer<LogSettings> configure;
    private Path logFolder;
    private final java.util.function.Function<java.awt.Window, FileDialogs> fileDialogs;
    private SessionEditor editor;
    private final JMenu edit = new JMenu("Edit");
    private final JTabbedPane tabs = new JTabbedPane();
    /** Keep lists and headers in tab order so selection and resize events reach the right view. */
    private final List<JList<SessionRow>> linkLists = new ArrayList<>();
    private final List<LinkHeader> headers = new ArrayList<>();
    private final javax.swing.JCheckBoxMenuItem showType = new javax.swing.JCheckBoxMenuItem("Type", true);
    private final javax.swing.JCheckBoxMenuItem showTarget = new javax.swing.JCheckBoxMenuItem("Target", true);
    private final SessionMenuBuilder menus = new SessionMenuBuilder(this, tabs);
    private List<Tab> displayed;
    private final javax.swing.JButton run = new javax.swing.JButton("Run Links");
    private final linkmanager.application.launch.BatchLauncher launcher;
    private final javax.swing.JButton delete = new javax.swing.JButton("Delete Links");
    private final javax.swing.JButton deleteSections = new javax.swing.JButton("Delete Sections");
    private final javax.swing.JButton mergeSections = new javax.swing.JButton("Delete Sections and Merge");
    private boolean refreshing;
    private boolean consecutive;
    /** Serialize file requests even when a modal prompt starts a nested event loop. */
    private boolean busy;
    /** Block edits while an operation can replace the editor. Ordinary Save uses a frozen revision. */
    private boolean switching;
    private final SessionManager manager;
    private final WindowLayout.Writer layoutWriter;
    private final java.util.concurrent.ScheduledExecutorService settingsWorker =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor();
    /** Replace queued layout writes during a drag to avoid writing each intermediate position. */
    private java.util.concurrent.ScheduledFuture<?> pendingLayout;
    private WindowLayout layout;
    private WindowLayout savedLayout;
    private final JSplitPane panes = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
    /** Remember the restored rectangle independently of the maximized screen bounds. */
    private java.awt.Rectangle normalBounds;

    /** Use the default layout without persisting subsequent window changes. */
    public MainWindow(SessionManager manager, java.util.function.Function<java.awt.Window, FileDialogs> fileDialogs,
            linkmanager.application.port.TargetLauncher platform) {
        this(manager, fileDialogs, platform, WindowLayout.DEFAULT, (previous, next) -> {});
    }

    /**
     * Builds the initial window and restores its saved layout.
     * Call on the Swing event dispatch thread. The caller controls when the window is shown.
     *
     * @param fileDialogs binds a picker to this window on the EDT
     * @param manager owned startup session, released when the window exits
     * @param platform worker-side launcher owned by this window
     */
    public MainWindow(SessionManager manager, java.util.function.Function<java.awt.Window, FileDialogs> fileDialogs,
            linkmanager.application.port.TargetLauncher platform, WindowLayout initial, WindowLayout.Writer writer) {
        this(manager, fileDialogs, platform, initial, writer, Diagnostics.NONE);
    }

    /** Bind the active editor, platform adapters and layout preferences on the Swing event thread. */
    public MainWindow(SessionManager manager, java.util.function.Function<java.awt.Window, FileDialogs> fileDialogs,
            linkmanager.application.port.TargetLauncher platform, WindowLayout initial, WindowLayout.Writer writer,
            Diagnostics log) {
        super("Link Manager");
        setIconImages(ApplicationIcons.WINDOWS);
        this.log = log;
        layoutWriter = writer;
        layout = savedLayout = initial;
        showType.setSelected(initial.showType);
        showTarget.setSelected(initial.showTarget);
        // Measure "Delete Links" before selection changes the labels.
        Dimension buttonSize = delete.getPreferredSize();
        run.setPreferredSize(buttonSize);
        delete.setPreferredSize(buttonSize);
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
        launcher = new linkmanager.application.launch.BatchLauncher(platform, notifications, javax.swing.SwingUtilities::invokeLater, log);
        launcher.activate(editor.revision().generation);
        manager.onNotification(message -> {
            log.log(WARN, "Recovery", "Recovery worker reported a problem");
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
        new InlineRenameEditor(tabs, () -> editor).install(tabs);
        bindDelete(tabs);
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
        javax.swing.JPanel actions = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 8, 5));
        run.addActionListener(e -> runSelected());
        actions.add(run);
        // Add one extra horizontal gap between Run and Delete.
        actions.add(javax.swing.Box.createHorizontalStrut(0));
        actions.add(delete);
        deleteSections.setToolTipText("Delete selected sections and all their links");
        mergeSections.setToolTipText("Remove selected section headers and keep their links");
        deleteSections.addActionListener(e -> menus.invokeList("Delete Section and Links"));
        mergeSections.addActionListener(e -> menus.invokeList("Delete Section and Merge"));
        actions.add(deleteSections);
        actions.add(mergeSections);
        // Keep the row at button height even when both actions are hidden.
        actions.add(javax.swing.Box.createVerticalStrut(
                Math.max(run.getPreferredSize().height, delete.getPreferredSize().height)));
        bottom.add(actions, java.awt.BorderLayout.NORTH);
        // The tabbed pane's computed minimum can grow to the entire split pane with many tabs.
        tabs.setMinimumSize(new Dimension(0, 100));
        panes.setTopComponent(tabs);
        panes.setBottomComponent(bottom);
        panes.setResizeWeight(1.0);
        panes.setPreferredSize(new Dimension(800, 520));
        setContentPane(panes);
        pack();
        defaults = getBounds();
        normalBounds = WindowPlacement.restore(initial, defaults);
        setBounds(normalBounds);
        validate();
        if (initial.maximized) {
            // Wait for the native window to acquire its maximized dimensions before clamping the split.
            addWindowListener(new WindowAdapter() {
                @Override public void windowOpened(WindowEvent event) {
                    javax.swing.SwingUtilities.invokeLater(() -> restoreDivider(initial.divider));
                }
            });
            setExtendedState(MAXIMIZED_BOTH);
        } else {
            restoreDivider(initial.divider);
        }
        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentMoved(java.awt.event.ComponentEvent e) { rememberWindow(); }
            @Override public void componentResized(java.awt.event.ComponentEvent e) { rememberWindow(); }
        });
        addWindowStateListener(e -> rememberWindow());
        panes.addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY, e -> rememberWindow());
    }

    /** Apply the saved split position once the panes have usable dimensions. */
    private void restoreDivider(int divider) {
        if (divider < 0 || !isDisplayable()) return;
        panes.setDividerLocation(Math.max(panes.getMinimumDividerLocation(),
                Math.min(divider, panes.getMaximumDividerLocation())));
        panes.doLayout();
    }

    /** Record window placement while retaining the last usable normal bounds. */
    private void rememberWindow() {
        if (settingsWorker.isShutdown() || (getExtendedState() & ICONIFIED) != 0) return;
        boolean maximized = (getExtendedState() & MAXIMIZED_BOTH) == MAXIMIZED_BOTH;
        if (!maximized) normalBounds = getBounds();
        saveLayout(layout.withWindow(normalBounds.x, normalBounds.y, normalBounds.width, normalBounds.height,
                panes.getDividerLocation(), maximized));
    }

    /** Propagate a user resize across tabs and queue the shared column preferences. */
    private void resized(LinkHeader source) {
        WindowLayout next = layout.withColumns(layout.showType, layout.showTarget,
                source.name.getPreferredWidth(), source.type.getPreferredWidth());
        headers.forEach(header -> header.applyWidths(next));
        saveLayout(next);
    }

    /** Collapse a drag into one write. Shutdown lets the final queued edit finish. */
    private void saveLayout(WindowLayout next) {
        layout = next;
        if (pendingLayout != null) pendingLayout.cancel(false);
        pendingLayout = settingsWorker.schedule(() -> {
            try {
                layoutWriter.save(savedLayout, next);
                savedLayout = next;
            } catch (java.io.IOException failure) {
                log.log(LogSettings.Level.ERROR, "Settings", "Layout save failed", failure);
                javax.swing.SwingUtilities.invokeLater(() ->
                        notifyUser("Could not save layout preferences: " + failure.getMessage()));
            }
        }, 250, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    /** Install portable preferences on the EDT once the application services are ready. */
    public void enableSettings(LogSettings initial, Appearance style, boolean needsRepair, LogSettings.Writer writer,
            java.util.function.Consumer<LogSettings> update, Path folder) {
        appearance = style;
        logging = initial;
        repair = needsRepair;
        preferences = writer;
        configure = update;
        logFolder = folder;
        settings = new javax.swing.JMenuItem("Settings…");
        settings.setAccelerator(KeyStroke.getKeyStroke("ctrl COMMA"));
        settings.addActionListener(event -> {
            if (!busy) new SettingsDialog(this, manager.path(), logging, appearance, repair, fileDialogs, logFolder).setVisible(true);
        });
        refreshEditMenu();
    }

    /** The modal dialog holds the editing gate. Serialize preference publication with pending drags. */
    void applySettings(SettingsDialog dialog, Path path, LogSettings next, Appearance style,
            boolean reset, boolean all, boolean close) {
        boolean replacement = !manager.path().equals(path);
        boolean changed = reset || logging.level != next.level || logging.sizeMB != next.sizeMB
                || logging.files != next.files || appearance.theme != style.theme || appearance.points != style.points;
        boolean staged = replacement && changed;
        if (staged && JOptionPane.showOptionDialog(dialog,
                "Preferences and session changes are saved separately.\n"
                + "Apply preferences now, then click Apply or OK again to open the selected session?",
                "Settings", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null,
                new String[]{"Apply preferences first", "Cancel"}, "Cancel") != 0) {
            dialog.completed(path, false, null, true);
            return;
        }
        boolean open = replacement && !staged;
        SessionEditor.Revision revision = editor.revision();
        Decision decision = open ? decide(Action.OPEN, dialog) : Decision.CLEAN;
        if (decision == Decision.CANCEL) {
            dialog.completed(manager.path(), false, null);
            return;
        }
        FileDialogs picker = fileDialogs.apply(dialog);
        SessionPrompts prompts = new SessionPrompts(dialog, manager.path().getParent(),
                (save, title, directory) -> save ? picker.choose(true, title, directory) : path, log);
        WindowLayout target = reset ? WindowLayout.DEFAULT.withColumns(all || layout.showType,
                all || layout.showTarget, WindowLayout.DEFAULT.nameWidth, WindowLayout.DEFAULT.typeWidth) : layout;
        busy = true;
        if (open) {
            guardSwitch();
        } else if (pendingLayout != null) pendingLayout.cancel(false);
        settingsWorker.execute(new SwingWorker<Boolean, Void>() {
            @Override protected Boolean doInBackground() throws Exception {
                if (open) return executeFile(Action.OPEN, revision, decision, prompts);
                try {
                    preferences.save(repair ? null : logging, next, savedLayout, target,
                            repair ? null : appearance, style);
                    savedLayout = target;
                    return true;
                } catch (java.io.IOException failure) {
                    log.log(LogSettings.Level.ERROR, "Settings", "Preferences save failed", failure);
                    throw failure;
                }
            }
            @Override protected void done() {
                finish();
                try {
                    if (!get()) {
                        dialog.completed(manager.path(), false, null);
                        return;
                    }
                    if (open) {
                        dialog.completed(manager.path(), close, null);
                        dialog.applied();
                        return;
                    }
                    repair = false;
                    logging = next;
                    configure.accept(next);
                    log.log(INFO, "Settings", "Preferences applied");
                    if (appearance.theme != style.theme || appearance.points != style.points) {
                        AppearanceStyle.install(style);
                        appearance = style;
                        javax.swing.SwingUtilities.updateComponentTreeUI(MainWindow.this);
                        run.setPreferredSize(null);
                        delete.setPreferredSize(null);
                        validate();
                        dialog.refreshStyle();
                    }
                    if (reset) {
                        layout = target;
                        showType.setSelected(target.showType);
                        showTarget.setSelected(target.showTarget);
                        headers.forEach(header -> {
                            header.applyWidths(target);
                            header.showColumns(target.showType, target.showTarget);
                        });
                        setExtendedState(NORMAL);
                        setBounds(WindowPlacement.restore(target, defaults));
                        validate();
                        panes.resetToPreferredSizes();
                        panes.doLayout();
                        rememberWindow();
                    }
                    dialog.completed(path, close && !staged, null, staged);
                    dialog.applied();
                } catch (Exception failure) {
                    Throwable cause = failure instanceof ExecutionException ? failure.getCause() : failure;
                    saveLayout(layout);
                    dialog.completed(staged ? path : manager.path(), false, cause, staged);
                }
            }
        });
    }

    /** Build visibility controls shared by all tab projections. */
    JMenu viewMenu() {
        JMenu view = new JMenu("View");
        for (javax.swing.JCheckBoxMenuItem item : new javax.swing.JCheckBoxMenuItem[]{showType, showTarget}) {
            view.add(item);
            item.addActionListener(e -> {
                saveLayout(layout.withColumns(showType.isSelected(), showTarget.isSelected(),
                        layout.nameWidth, layout.typeWidth));
                headers.forEach(h -> h.showColumns(layout.showType, layout.showTarget));
            });
        }
        return view;
    }

    /** Rebuilds controls when a command changes the number of tabs. */
    private void rebuildTabs() {
        int selected = tabs.getSelectedIndex();
        refreshing = true;
        String active = selected < 0 ? null : displayed.get(selected).id;
        tabs.removeAll();
        linkLists.clear();
        displayed = editor.tabs();
        headers.clear();
        for (Tab tab : editor.tabs()) {
            int index = linkLists.size();
            JList<SessionRow> links = new JList<SessionRow>(SessionRow.rows(tab)) {
                private static final long serialVersionUID = 1L;
                private boolean togglingRow;

                @Override public javax.swing.JToolTip createToolTip() {
                    javax.swing.JToolTip tip = super.createToolTip();
                    tip.putClientProperty("html.disable", Boolean.TRUE);
                    return tip;
                }

                @Override public String getToolTipText(MouseEvent event) {
                    return ((SessionRowRenderer) getCellRenderer()).tooltip(this, event);
                }

                @Override protected void processMouseEvent(MouseEvent event) {
                    // Handle the press before Swing toggles the header alone and filters out links.
                    if (javax.swing.SwingUtilities.isLeftMouseButton(event)) {
                        if (event.getID() == MouseEvent.MOUSE_PRESSED) {
                            togglingRow = toggleRow(event);
                            if (togglingRow) return;
                        } else if (event.getID() == MouseEvent.MOUSE_RELEASED && togglingRow) {
                            togglingRow = false;
                            return;
                        }
                    }
                    super.processMouseEvent(event);
                }

                private boolean toggleRow(MouseEvent event) {
                    if (!isEnabled() || index != tabs.getSelectedIndex() || !event.isControlDown()
                            || event.isShiftDown() || event.isAltDown() || event.isMetaDown()) return false;
                    int hit = locationToIndex(event.getPoint());
                    if (hit < 0 || !getCellBounds(hit, hit).contains(event.getPoint())) return false;
                    SessionRow row = getModel().getElementAt(hit);
                    if (row.link != null) return false;
                    requestFocusInWindow();
                    selectRange(row, Range.SECTION, true);
                    return true;
                }
            };
            links.setTransferHandler(new SessionTransferHandler(links, editor, index,
                    this::notifyUser));
            new InlineRenameEditor(tabs, () -> editor).install(links);
            links.addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusLost(java.awt.event.FocusEvent event) { consecutive = false; }
                @Override public void focusGained(java.awt.event.FocusEvent event) { refreshEditMenu(); }
            });
            bind(links, "ctrl A", "Expand Selection");
            bind(links, "S", "Add Section");
            bind(links, "ctrl G", "Add Section");
            bind(links, "ctrl L", "Add Link");
            bind(links, "R", "Run Selected Links");
            bindDelete(links);
            bind(links, "shift DELETE", "Delete Section and Merge");
            links.setDropMode(DropMode.INSERT);
            links.setDragEnabled(true);
            links.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mouseClicked(java.awt.event.MouseEvent event) {
                    if (!links.isEnabled() || !javax.swing.SwingUtilities.isLeftMouseButton(event)
                            || event.getModifiersEx() != 0 || index != tabs.getSelectedIndex()) return;
                    int hit = links.locationToIndex(event.getPoint());
                    if (hit < 0 || !links.getCellBounds(hit, hit).contains(event.getPoint())) return;
                    SessionRow row = links.getModel().getElementAt(hit);
                    if (row.link == null) selectRange(row, Range.SECTION, false);
                }
            });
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
            PaneFocus.install(linkPane, links);
            LinkHeader header = new LinkHeader(links, mode -> {
                if (switching || tabs.getSelectedComponent() != linkPane) return;
                resetSelectionCycle();
                editor.commands(index).sort(mode.equals(editor.tabs().get(index).sort) ? "CUSTOM" : mode);
            }, this::resized);
            headers.add(header);
            header.applyWidths(layout);
            header.showColumns(layout.showType, layout.showTarget);
            header.showSort(tab.sort);
            linkPane.setColumnHeaderView(header);
            links.setCellRenderer(new SessionRowRenderer(header));
            javax.swing.ToolTipManager.sharedInstance().registerComponent(links);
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
        if (isDisplayable()) rememberWindow();
        settingsWorker.shutdown();
        launcher.close();
        super.dispose();
    }

    /** Derive menu actions from the current tab and selection whenever their context changes. */
    private void refreshEditMenu() {
        if (refreshing || switching) return;
        int index = tabs.getSelectedIndex();
        if (index >= 0 && index < editor.tabs().size()) {
            JList<SessionRow> current = linkLists.get(index);
            java.util.List<SessionRow> selectedRows = current.getSelectedValuesList();
            long linkCount = selectedRows.stream().filter(row -> row.link != null).count();
            long sectionCount = selectedRows.size() - linkCount;
            String sectionLabel = sectionCount == 1 ? "Delete Section" : "Delete Sections";
            deleteSections.setText(sectionLabel);
            mergeSections.setText(sectionLabel + " and Merge");
            deleteSections.setVisible(sectionCount > 0);
            mergeSections.setVisible(sectionCount > 0);
            deleteSections.setEnabled(sectionCount > 0);
            mergeSections.setEnabled(sectionCount > 0);
            run.setText(SessionMenuBuilder.linkLabel("Run", linkCount));
            delete.setText(SessionMenuBuilder.linkLabel("Delete", linkCount));
            run.setEnabled(linkCount > 0);
            delete.setEnabled(linkCount > 0);
            run.setVisible(linkCount > 0);
            delete.setVisible(linkCount > 0);
            menus.populateEditMenu(edit, editor.tabs().get(index), current, tabs.getTabCount() > 1, linkCount);
            if (settings != null) {
                edit.addSeparator();
                edit.add(settings);
            }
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
                    headers.get(i).showSort(tab.sort);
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

    /** Check whether the current window state permits a history operation. */
    private boolean historyBlocked() {
        return switching || (getFocusOwner() instanceof javax.swing.text.JTextComponent
                && ((javax.swing.text.JTextComponent) getFocusOwner()).isEditable());
    }

    /** Reapply the next history entry when the editing gate permits it. */
    void redo() {
        if (historyBlocked() || !editor.canRedo()) return;
        consecutive = false;
        editor.redo();
    }

    /** Restore one history entry or the opening snapshot according to the requested scope. */
    void undo(boolean all) {
        if (historyBlocked() || !editor.canUndo()) return;
        consecutive = false;
        if (all && JOptionPane.showConfirmDialog(this, "Restore the session as it was when opened?\n"
                + "This permanently clears both Undo and Redo histories and cannot be undone.\n"
                + "Use Save to write the restored session to disk.",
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
        return decide(action, this);
    }

    /** Resolve pending changes relative to the initiating window, including a settings dialog. */
    private Decision decide(Action action, java.awt.Window parent) {
        if (!editor.hasPendingChanges()) {
            return Decision.CLEAN;
        }
        boolean save = action == Action.SAVE;
        String[] choices = save ? new String[]{"Save", "Cancel"} : new String[]{"Save", "Discard", "Cancel"};
        int answer = JOptionPane.showOptionDialog(parent, "Save changes to " + manager.path() + "?",
                "Link Manager", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, choices, choices[0]);
        if (answer == 0) {
            return Decision.SAVE;
        }
        return !save && answer == 1 ? Decision.DISCARD : Decision.CANCEL;
    }

    /** Modal dialogs still process queued folder imports on the event thread. */
    private void guardSwitch() {
        switching = true;
        edit.setEnabled(false);
        run.setEnabled(false);
        delete.setEnabled(false);
        deleteSections.setEnabled(false);
        mergeSections.setEnabled(false);
        linkLists.forEach(list -> list.setEnabled(false));
    }

    /** One gate for menu accelerators and window closing, including nested modal event loops. */
    void request(Action action) {
        if (busy) {
            return;
        }
        consecutive = false;
        busy = true;
        // Capture the exact revision authorized by the prompt before the worker starts.
        SessionEditor.Revision revision = editor.revision();
        Decision decision = decide(action);
        if (decision == Decision.CANCEL) {
            busy = false;
            return;
        }
        // A regular save may overlap later edits. Switching sessions invalidates the entire view.
        SessionPrompts dialogs = new SessionPrompts(
                this, manager.path().getParent(), fileDialogs.apply(this), log);
        if (action != Action.SAVE) {
            guardSwitch();
            setEnabled(false);
        }
        // Perform file work off the event thread. The completion callback restores controls on every exit path.
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() throws Exception {
                return executeFile(action, revision, decision, dialogs);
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

    /** Run the lifecycle decision on a worker. Return false for cancellation and propagate I/O failures. */
    private boolean executeFile(Action action, SessionEditor.Revision revision, Decision decision,
            SessionPrompts dialogs) throws java.io.IOException {
        long start = System.nanoTime();
        String operation = action + " generation=" + revision.generation + " revision=" + revision.number;
        log.log(DEBUG, "Session", "Begin " + operation);
        try {
            boolean success = SessionLifecycle.run(manager, action, revision, decision, dialogs,
                    message -> javax.swing.SwingUtilities.invokeLater(() -> notifyUser(message)));
            log.log(INFO, "Session", operation + (success ? " completed" : " canceled"));
            return success;
        } catch (java.io.IOException | RuntimeException failure) {
            log.log(LogSettings.Level.ERROR, "Session", operation + " failed", failure);
            throw failure;
        } finally {
            log.log(DEBUG, "Session", operation + " durationUs=" + (System.nanoTime() - start) / 1000);
        }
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

    /** Route Delete through the same selection rules as the menu. */
    private void bindDelete(javax.swing.JComponent component) {
        component.getInputMap().put(KeyStroke.getKeyStroke("DELETE"), "deleteSelection");
        component.getActionMap().put("deleteSelection", new javax.swing.AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) {
                int index = tabs.getSelectedIndex();
                if (switching || index < 0 || !component.isEnabled()) return;
                if (component == tabs) {
                    resetSelectionCycle();
                    new SessionEditingController(tabs, editor, editor.tabs().get(index), null,
                            java.util.Collections.emptyList()).run("Delete Tab");
                    return;
                }
                JList<SessionRow> list = listAt(index);
                int lead = list.getLeadSelectionIndex();
                if (component != list || list.isSelectionEmpty()) return;
                if (!list.isSelectedIndex(lead)) lead = list.getSelectedIndex();
                menus.invokeList(list.getModel().getElementAt(lead).link == null
                        ? "Delete Section and Links" : "Delete Selected Links");
            }
        });
    }

    /** Map a list keystroke to its named command in the active context. */
    private void bind(JList<?> list, String key, String label) {
        list.getInputMap().put(KeyStroke.getKeyStroke(key), label);
        list.getActionMap().put(label, new javax.swing.AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) {
                menus.invokeList(label);
            }
        });
    }

    enum Range { LINKS, SECTION, TAB }

    /** Ctrl+A retains its two stages independently of the explicit menu commands. */
    void expandSelection(SessionRow row) {
        selectRange(row, consecutive ? Range.TAB : Range.SECTION, false);
        consecutive = true;
    }

    /** Extend or toggle the requested range around the supplied row. */
    void selectRange(SessionRow row, Range range, boolean toggle) {
        JList<SessionRow> list = linkLists.get(tabs.getSelectedIndex());
        javax.swing.ListModel<SessionRow> rows = list.getModel();
        int lead = 0;
        if (row != null) {
            while (lead < rows.getSize() && rows.getElementAt(lead) != row) lead++;
        }
        if (lead == rows.getSize()) return;
        int first = 0, last = rows.getSize() - 1;
        if (range != Range.TAB) {
            first = last = lead;
            while (first > 0 && rows.getElementAt(first - 1).section == row.section) first--;
            while (last + 1 < rows.getSize() && rows.getElementAt(last + 1).section == row.section) last++;
            if (range == Range.LINKS) {
                first++;
                if (first > last) return;
                lead = Math.max(first, lead);
            }
        }
        // Explicit groups include headers. Keep ordinary Ctrl/Shift selection filtering intact.
        consecutive = false;
        refreshing = true;
        try {
            if (toggle) {
                int i = first;
                while (i <= last && list.isSelectedIndex(i)) i++;
                if (i > last) list.removeSelectionInterval(first, last);
                else list.addSelectionInterval(first, last);
            } else {
                list.setSelectionInterval(first, last);
            }
            ((javax.swing.DefaultListSelectionModel) list.getSelectionModel()).moveLeadSelectionIndex(lead);
        } finally {
            refreshing = false;
        }
        refreshEditMenu();
    }

    /** Return the editor currently bound to the window after any completed switch. */
    SessionEditor currentEditor() { return editor; }
    boolean isSwitching() { return switching; }
    void resetSelectionCycle() { consecutive = false; }

    /** Show each new message while retaining the full scrollback. */
    public void notifyUser(String message) {
        notifications.publish(message);
    }
    JList<SessionRow> listAt(int index) { return linkLists.get(index); }
}
