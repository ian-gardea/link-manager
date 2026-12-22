package linkmanager.ui.swing;

import java.io.ByteArrayInputStream;
import java.nio.file.*;
import java.util.*;
import javax.swing.*;
import linkmanager.SessionServices;
import linkmanager.application.session.*;
import linkmanager.model.*;
import linkmanager.storage.ledger.RecoveryLedger;
import linkmanager.storage.xml.SessionReader;
import linkmanager.storage.xml.SessionWriter;
import static linkmanager.model.SessionFixtures.*;

/** Standalone assertion suite with disposable Windows fixtures. Run with -ea. */
public final class EditingCheck {
    private static void folderDrop(Path root) throws Exception {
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
            // Missing folders must fail before publishing a batch.
        }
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
        assert find(context, "Run Selected Links").isEnabled();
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
        JList<SessionRow> active = frame.listAt(0);
        active.setSelectedIndex(0);
        JMenuItem run = find(frame.getJMenuBar().getMenu(1).getPopupMenu(), "Run Selected Links");
        assert !run.isEnabled();
        JPanel bottom = (JPanel) ((JSplitPane) frame.getContentPane()).getBottomComponent();
        java.awt.BorderLayout layout = (java.awt.BorderLayout) bottom.getLayout();
        JPanel actions = (JPanel) layout.getLayoutComponent(java.awt.BorderLayout.NORTH);
        assert layout.getLayoutComponent(java.awt.BorderLayout.CENTER) instanceof NotificationPane;
        JButton button = (JButton) actions.getComponent(0);
        assert button.getText().equals("Run") && !button.isEnabled();
        assert ((JButton) actions.getComponent(1)).getText().equals("Delete");
        active.setSelectedIndices(new int[]{1, 52});
        assert button.isEnabled();
        Object key = active.getInputMap().get(KeyStroke.getKeyStroke("R"));
        assert "Run Selected Links".equals(key);
        SessionEditor.Revision before = e.revision();
        String redo = e.redoDescription();
        long start = System.nanoTime();
        active.getActionMap().get(key).actionPerformed(null);
        JTextArea messages = child(frame, JTextArea.class);
        assert messages.getText().endsWith("Running 2 selected links.");
        messages.paintImmediately(messages.getVisibleRect());
        System.out.print("progress " + elapsed(start) + " ");
        assert before == e.revision() && java.util.Objects.equals(redo, e.redoDescription());
        assert active.getSelectedIndices().length == 2;
        start = System.nanoTime();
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
        folderDrop(root);
        System.out.println("Folder enumeration passed");
        Path session = Files.write(root.resolve("test.xml"), SessionWriter.encode(fixture(20,50)));
        try (SessionManager manager = SessionServices.manager(root)) {
            manager.open(session);
            SessionEditor editor = manager.editor();
            MainWindow[] frame = new MainWindow[1];
            try {
                SwingUtilities.invokeAndWait(() -> {
                    frame[0] = new MainWindow(manager, linkmanager.platform.windows.SessionDialogs::bind, target -> {
                        try {
                            new java.util.concurrent.CountDownLatch(1).await();
                        } catch (InterruptedException stop) {
                            Thread.currentThread().interrupt();
                        }
                        return java.util.Optional.empty();
                    });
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
