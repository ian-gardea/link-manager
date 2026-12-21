package linkmanager.ui.swing;

import java.io.ByteArrayInputStream;
import java.nio.file.*;
import java.util.*;
import javax.swing.*;
import linkmanager.application.session.*;
import linkmanager.model.*;
import linkmanager.storage.session.*;
import linkmanager.storage.ledger.RecoveryLedger;

/** Standalone assertion suite with disposable Windows fixtures. Run with -ea. */
public final class EditingCheck {
    private static Link link(String id, String name) {
        return new Link(id, name, "PATH", "relative path & snow ☃", Collections.emptyList(), null);
    }

    private static List<Tab> fixture(int count, int size) {
        List<Tab> tabs = new ArrayList<>();
        for (int t = 0; t < count; t++) {
            List<Section> sections = new ArrayList<>();
            for (int s = 0; s < 5; s++) {
                List<Link> links = new ArrayList<>();
                String key = "s" + t + "-" + s;
                for (int i = 0; i < size; i++) links.add(link(key + "-" + i, "Item " + (size - i)));
                sections.add(new Section(key, "Duplicate", links));
            }
            tabs.add(new Tab("t" + t, "Tab " + t, true, "CUSTOM", sections));
        }
        return tabs;
    }

    /** Every accepted command must round-trip and undo to the exact preceding snapshot. */
    private static void check(SessionEditor editor, Runnable command) throws Exception {
        SessionEditor.Revision before = editor.revision();
        command.run();
        assert editor.revision().number == before.number + 1;
        assert editor.hasPendingChanges();
        assert SessionReader.read(new ByteArrayInputStream(SessionWriter.encode(editor.tabs()))).equals(editor.tabs());
        List<Tab> after = editor.tabs();
        assert !editor.canRedo();
        editor.undo();
        assert editor.canRedo();
        editor.redo();
        assert editor.tabs().equals(after) && !editor.canRedo() && editor.canUndo();
        assert editor.revision().number == before.number + 3;
        editor.undo();
        assert editor.tabs().equals(before.tabs) && !editor.hasPendingChanges() && !editor.canUndo();
    }

    private static void model(Path root) throws Exception {
        SessionEditor e = new SessionEditor(fixture(2,3), (a,b,c) -> {});
        List<Section> sections = e.tabs().get(0).sections;
        Section first = sections.get(0);
        Link one = first.links.get(0);
        SessionEditCommands stale = e.commands(0);
        check(e, () -> e.commands(0).addTab(1));
        assert !stale.clear();
        check(e, () -> e.commands(0).deleteTab());
        check(e, () -> e.commands(0).clear());
        check(e, () -> e.commands(0).renameTab("雪 & < >"));
        check(e, () -> e.commands(0).addSection(one,"Split"));
        check(e, () -> e.commands(0).renameSection(first, "Renamed"));
        check(e, () -> e.commands(0).boundary(sections.get(1),one,false));
        for (boolean merge : new boolean[]{true,false}) {
            check(e, () -> {
                e.commands(0).deleteSections(Arrays.asList(first,sections.get(1),sections.get(3)),merge);
                List<Section> result = e.tabs().get(0).sections;
                assert result.size() == (merge ? 3 : 2);
                assert result.get(0).links.size() == (merge ? 6 : 3);
                assert result.get(0).name.equals(merge ? "Default" : "Duplicate");
            });
        }
        check(e, () -> e.commands(0).sort("NAME"));
        check(e, () -> e.commands(0).sort("TYPE"));
        check(e, () -> e.commands(0).renameLink(first, one,"Duplicate"));
        check(e, () -> e.commands(0).deleteLinks(first.links));
        check(e, () -> e.commands(0).move(first.links,1,null));
        check(e, () -> e.commands(0).move(first.links,1,e.tabs().get(1).sections.get(0)));
        check(e, () -> e.commands(0).moveLinks(first.links,sections.get(1),null));
        for (Link target : Arrays.asList(new Link("path","雪","PATH","other path",Collections.emptyList(),null),
                new Link("web","雪","WEB","https://example.org/?a=1&b=2",Collections.emptyList(),null),
                new Link("app","雪","APP","a b.exe",Arrays.asList("", "\"x\"", "  y "),"dir name"),
                new Link("cmd","雪","CMD"," echo \"x\" | find & echo > out ",Collections.emptyList(),null))) {
            check(e, () -> e.commands(0).insert(first,Collections.singletonList(target),null));
            check(e, () -> e.commands(0).updateLinkTarget(first,one,target.targetType,target.target,
                    target.arguments,target.workingDirectory));
        }
        try {
            e.commands(0).addSection(first,"  ");
            throw new AssertionError();
        } catch (IllegalArgumentException expected) {
            assert !e.canUndo();
        }
        for (String invalid : Arrays.asList("ftp://example.org","https://","https://bad host")) {
            try {
                SessionValidator.validate(new Link("invalid","test","WEB",invalid,Collections.emptyList(),null));
                throw new AssertionError(invalid);
            } catch (IllegalArgumentException expected) {
                assert !e.canUndo();
            }
        }
        Link lower = link("lower","same");
        Link upper = link("upper","SAME");
        Section tied = new Section("tied","ties",Arrays.asList(lower,upper));
        for (String mode : Arrays.asList("NAME","TYPE","CUSTOM")) {
            Tab tab = new Tab("ties","ties",false,mode,Collections.singletonList(tied));
            assert SessionEditCommands.visibleLinks(tab,tied).equals(tied.links);
        }
        Path folder = Files.createDirectory(root.resolve("source"));
        assert SessionTransferHandler.enumerate(folder).isEmpty();
        Files.createFile(Files.createDirectory(folder.resolve("nested")).resolve("ignored"));
        Files.createFile(folder.resolve("z ☃.txt"));
        Files.createFile(folder.resolve("A.lnk"));
        List<Link> batch = SessionTransferHandler.enumerate(folder);
        assert batch.size() == 2 && batch.get(0).name.equals("A.lnk");
        for (int i = 0; i < 300; i++) Files.createFile(folder.resolve("file " + i));
        assert SessionTransferHandler.enumerate(folder).size() == 302;
        try {
            SessionTransferHandler.enumerate(root.resolve("absent"));
            throw new AssertionError();
        } catch (NoSuchFileException expected) {
            assert !e.canUndo();
        }
        SessionEditor empty = new SessionEditor(Collections.singletonList(
                new Tab("blank","Default",true,"TYPE",Collections.emptyList())),(a,b,c) -> {});
        check(empty, () -> empty.commands(0).deleteTab());
        check(empty, () -> {
            empty.commands(0).insert(null,batch,"source");
            assert empty.tabs().get(0).name.equals("source");
            assert empty.tabs().get(0).sections.get(0).links.equals(batch);
        });
        empty.commands(0).renameTab("Explicit");
        empty.save();
        empty.commands(0).insert(null,batch,"source");
        assert empty.tabs().get(0).name.equals("Explicit");
        empty.save();
        empty.undo();
        assert empty.hasPendingChanges();
        empty.undoAll();
        assert !empty.canUndo() && !empty.canRedo() && empty.hasPendingChanges();
    }

    /** Locate commands by their visible labels, tolerating separators. */
    private static JMenuItem find(JPopupMenu menu, String label) {
        for (java.awt.Component item : menu.getComponents()) {
            if (item instanceof JMenuItem && label.equals(((JMenuItem) item).getText())) return (JMenuItem) item;
        }
        return null;
    }

    /** Exercise the actual Swing listeners without sending global keyboard or mouse input. */
    private static void interaction(MainWindow frame, SessionEditor editor) {
        JTabbedPane tabs = (JTabbedPane) ((JSplitPane) frame.getContentPane()).getTopComponent();
        JList<?> list = (JList<?>) ((JScrollPane) tabs.getSelectedComponent()).getViewport().getView();
        list.setSelectedIndices(new int[]{1,2});
        java.awt.Rectangle cell = list.getCellBounds(1,1);
        java.awt.event.MouseEvent popup = new java.awt.event.MouseEvent(list,
                java.awt.event.MouseEvent.MOUSE_RELEASED, 1000, 0, 4, cell.y + 2, 1, true,
                java.awt.event.MouseEvent.BUTTON3);
        for (java.awt.event.MouseListener listener : list.getMouseListeners()) {
            if (listener instanceof PopupListener) listener.mouseReleased(popup);
        }
        MenuElement[] path = MenuSelectionManager.defaultManager().getSelectedPath();
        JPopupMenu context = (JPopupMenu) path[0];
        assert find(context,"Edit Link Target") == null;
        assert find(context,"Move to Tab") != null;
        assert list.getSelectedIndices().length == 2;
        context.setVisible(false);
        SessionEditor.Revision original = editor.revision();
        SwingUtilities.invokeLater(() -> {
            for (java.awt.Window owned : frame.getOwnedWindows()) {
                if (owned instanceof JDialog && owned.isShowing()) owned.dispose();
            }
        });
        find(context,"Delete Selected Links").doClick(0);
        assert editor.revision() == original && list.getSelectedIndices().length == 2;
        list.setSelectedIndex(1);
        for (java.awt.event.MouseListener listener : list.getMouseListeners()) {
            if (!(listener instanceof InlineRenameEditor)) continue;
            for (int pass = 0; pass < 2; pass++) {
                for (int click = 0; click < 2; click++) {
                    listener.mouseClicked(new java.awt.event.MouseEvent(list, java.awt.event.MouseEvent.MOUSE_CLICKED,
                            2000 + pass * 2000 + click * 800, 0, 4, cell.y + 2, 1, false,
                            java.awt.event.MouseEvent.BUTTON1));
                }
                JTextField field = (JTextField) frame.getLayeredPane().getComponentsInLayer(JLayeredPane.POPUP_LAYER)[0];
                field.setText("Inline");
                if (pass == 0) {
                    field.getActionForKeyStroke(KeyStroke.getKeyStroke("ESCAPE")).actionPerformed(
                            new java.awt.event.ActionEvent(field,0,"escape"));
                    assert editor.revision() == original;
                } else {
                    field.postActionEvent();
                    assert editor.tabs().get(0).sections.get(0).links.get(0).name.equals("Inline");
                    editor.undo();
                }
            }
        }
        JMenu edit = frame.getJMenuBar().getMenu(1);
        find(edit.getPopupMenu(),"Add Tab").doClick(0);
        assert tabs.getTabCount() == 21 && tabs.getSelectedIndex() == 1;
        String description = " \"Tab " + editor.tabs().get(1).name + " added\"";
        JMenuItem undo = find(edit.getPopupMenu(), "Undo" + description);
        assert undo.isEnabled() && KeyStroke.getKeyStroke("ctrl Z").equals(undo.getAccelerator());
        undo.doClick(0);
        assert !find(edit.getPopupMenu(), "Undo").isEnabled();
        assert tabs.getTabCount() == 20;
        JMenuItem redo = find(edit.getPopupMenu(), "Redo" + description);
        assert redo.isEnabled() && KeyStroke.getKeyStroke("ctrl Y").equals(redo.getAccelerator());
        redo.doClick(0);
        assert tabs.getTabCount() == 21 && !find(edit.getPopupMenu(), "Redo").isEnabled();
        assert child(frame, JTextArea.class).getText().contains("Redid \"Tab ");
        find(edit.getPopupMenu(), "Undo" + description).doClick(0);
        tabs.setSelectedIndex(0);
        assert !editor.hasPendingChanges();
        System.out.println("Swing commands passed");
    }

    private static long elapsed(long start) {
        return (System.nanoTime() - start) / 1000000;
    }

    /** Include synchronous Swing refresh and painting, excluding human confirmation time. */
    private static void trial(MainWindow frame, SessionEditor e) {
        JTabbedPane tabs = (JTabbedPane) ((JSplitPane) frame.getContentPane()).getTopComponent();
        long start = System.nanoTime();
        tabs.setSelectedIndex(1);
        tabs.paintImmediately(tabs.getBounds());
        long change = elapsed(start);
        JList<?> list = (JList<?>) ((JScrollPane) tabs.getSelectedComponent()).getViewport().getView();
        list.setSelectedIndex(1);
        javax.swing.Action select = list.getActionMap().get(list.getInputMap().get(KeyStroke.getKeyStroke("ctrl A")));
        select.actionPerformed(null);
        assert list.getSelectedIndices().length == 50;
        select.actionPerformed(null);
        assert list.getSelectedIndices().length == 5;
        list.setSelectedIndex(1);
        list.addSelectionInterval(0,0);
        assert list.getSelectedIndices().length == 1;
        list.setSelectedIndex(1);
        start = System.nanoTime();
        e.commands(1).sort("NAME");
        tabs.paintImmediately(tabs.getBounds());
        long sort = elapsed(start);
        assert ((SessionRow) list.getSelectedValue()).link.id.equals("s1-0-0");
        start = System.nanoTime();
        e.commands(1).insert(null,Collections.singletonList(link("added","New")),null);
        long insert = elapsed(start);
        Section s = e.tabs().get(1).sections.get(0);
        start = System.nanoTime();
        e.commands(1).renameLink(s,s.links.get(0),"Renamed");
        long rename = elapsed(start);
        start = System.nanoTime();
        e.commands(1).move(e.tabs().get(1).sections.get(0).links,2,null);
        long move = elapsed(start);
        start = System.nanoTime();
        List<Section> sections = e.tabs().get(1).sections;
        e.commands(1).boundary(sections.get(2),sections.get(1).links.get(2),false);
        long boundary = elapsed(start);
        start = System.nanoTime();
        e.undo();
        long undo = elapsed(start);
        start = System.nanoTime();
        e.undoAll();
        long all = elapsed(start);
        tabs.setSelectedIndex(0);
        System.out.printf("switch %d sort %d insert %d rename %d move %d boundary %d undo %d all %d%n",
                change,sort,insert,rename,move,boundary,undo,all);
    }

    private static <T extends java.awt.Component> T child(java.awt.Container root, Class<T> type) {
        for (java.awt.Component component : root.getComponents()) {
            if (type.isInstance(component)) return type.cast(component);
            if (component instanceof java.awt.Container) {
                T result = child((java.awt.Container) component, type);
                if (result != null) return result;
            }
        }
        return null;
    }

    /** Authorize Save in the test window and time through insertion of its status text. */
    private static long confirmedSave(MainWindow frame) throws Exception {
        java.util.concurrent.CountDownLatch saved = new java.util.concurrent.CountDownLatch(1);
        long[] times = new long[2];
        SwingUtilities.invokeAndWait(() -> {
            JTextArea notifications = child(frame, JTextArea.class);
            notifications.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { }
                @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { }
                @Override public void insertUpdate(javax.swing.event.DocumentEvent event) {
                    if (notifications.getText().endsWith("Session saved.")) {
                        times[1] = System.nanoTime();
                        saved.countDown();
                        event.getDocument().removeDocumentListener(this);
                    }
                }
            });
            SwingUtilities.invokeLater(() -> {
                for (java.awt.Window owned : frame.getOwnedWindows()) {
                    if (owned instanceof JDialog && owned.isShowing()) {
                        JOptionPane prompt = child(owned, JOptionPane.class);
                        times[0] = System.nanoTime();
                        prompt.setValue("Save");
                        return;
                    }
                }
            });
            frame.getJMenuBar().getMenu(0).getItem(3).doClick(0);
        });
        if (!saved.await(10,java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("Save timeout");
        return (times[1] - times[0]) / 1000000;
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("editing trials ");
        model(root);
        System.out.println("Model passed");
        Path session = Files.write(root.resolve("test.xml"), SessionWriter.encode(fixture(20,50)));
        try (SessionManager manager = new SessionManager(root)) {
            manager.open(session);
            SessionEditor editor = manager.editor();
            MainWindow[] frame = new MainWindow[1];
            try {
                SwingUtilities.invokeAndWait(() -> {
                    frame[0] = new MainWindow(manager);
                    frame[0].setVisible(true);
                });
                SwingUtilities.invokeAndWait(() -> {
                    for (int i = 1; i <= 30; i++) frame[0].notifyUser("Message " + i);
                });
                SwingUtilities.invokeAndWait(() -> {
                    JTextArea area = child(frame[0], JTextArea.class);
                    JScrollPane pane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, area);
                    JScrollBar bar = pane.getVerticalScrollBar();
                    assert bar.isVisible() && bar.getValue() + bar.getVisibleAmount() == bar.getMaximum();
                    bar.setValue(0);
                    assert bar.getValue() == 0 && area.getText().startsWith("Startup session:");
                    assert area.getText().endsWith("Message 30");
                });
                SwingUtilities.invokeAndWait(() -> interaction(frame[0],editor));
                for (int i = 1; i <= 5; i++) {
                    String title = "Trial " + i;
                    SwingUtilities.invokeAndWait(() -> trial(frame[0],editor));
                    long start = System.nanoTime();
                    SwingUtilities.invokeAndWait(() -> editor.commands(0).renameTab(title));
                    RecoveryLedger ledger = new RecoveryLedger(root);
                    boolean found = false;
                    while (!found && elapsed(start) < 10000) {
                        Thread.sleep(60);
                        for (RecoveryLedger.Candidate candidate : ledger.candidates()) {
                            RecoveryLedger.Image image = ledger.read(candidate);
                            if (image != null && image.revision == editor.revision().number) {
                                assert SessionReader.read(new ByteArrayInputStream(image.xml)).equals(editor.tabs());
                                found = true;
                            }
                        }
                    }
                    assert found;
                    long capture = elapsed(start);
                    long save = confirmedSave(frame[0]);
                    System.out.println("capture " + capture + " confirmed save " + save);
                    assert !editor.hasPendingChanges();
                }
            } finally {
                SwingUtilities.invokeAndWait(() -> frame[0].dispose());
            }
        }
        assert SessionReader.read(new ByteArrayInputStream(Files.readAllBytes(session))).get(0).name.equals("Trial 5");
        System.out.println("Editing passed");
    }
}
