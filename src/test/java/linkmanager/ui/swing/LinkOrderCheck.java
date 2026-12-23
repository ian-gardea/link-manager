package linkmanager.ui.swing;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.swing.JList;
import javax.swing.SwingUtilities;
import linkmanager.application.session.SessionEditor;
import linkmanager.model.Link;
import linkmanager.model.Section;
import linkmanager.model.Tab;
import linkmanager.model.target.ApplicationTarget;
import linkmanager.storage.session.SessionStore;
import linkmanager.storage.xml.SessionReader;

/** Standalone regression check. Run with java -ea using the main and test classes. */
public final class LinkOrderCheck {
    /** Exercise the same row gaps Swing reports in INSERT mode, including an empty section. */
    private static void checkSectionMoves(Tab tab) {
        Section first = tab.sections.get(0);
        Section empty = tab.sections.get(1);
        Section last = new Section("last", "Last", Collections.emptyList());
        Tab original = tab.withSections(Arrays.asList(first, empty, last));
        SessionEditor editor = new SessionEditor(Collections.singletonList(original), (a,b,c) -> {});
        JList<SessionRow> list = new JList<>(SessionRow.rows(original));
        SessionTransferHandler handler = new SessionTransferHandler(list, editor, 0);
        editor.onChange(message -> list.setModel(SessionRow.rows(editor.tabs().get(0))));
        list.setSelectionInterval(0, 4);
        assert handler.createTransferable(list) == null;
        list.setSelectionInterval(0, 3);
        assert handler.createTransferable(list) != null;
        handler.exportDone(list, null, 0);
        List<SessionRow> heading = Collections.singletonList(list.getModel().getElementAt(0));
        for (int gap = 0; gap <= 4; gap++) assert !handler.move(heading, gap);
        List<SessionRow> middle = Collections.singletonList(list.getModel().getElementAt(4));
        for (int gap = 1; gap <= 5; gap++) assert !handler.move(middle, gap);
        assert !editor.canUndo();
        assert handler.move(heading, 5);
        Tab moved = editor.tabs().get(0);
        assert moved.sections.equals(Arrays.asList(empty, first, last));
        assert moved.sections.get(1) == first && moved.sort.equals("NAME");
        editor.undo();
        assert editor.tabs().get(0).equals(original) && !editor.canUndo();
        editor.redo();
        assert editor.tabs().get(0).equals(moved);
        assert handler.move(Collections.singletonList(list.getModel().getElementAt(1)), 6);
        assert editor.tabs().get(0).sections.equals(Arrays.asList(empty, last, first));
        assert handler.move(Collections.singletonList(list.getModel().getElementAt(2)), 0);
        assert editor.tabs().get(0).sections.equals(Arrays.asList(first, empty, last));
    }

    private static void checkRowStyles(JList<SessionRow> list) {
        LinkHeader header = new LinkHeader(list, ignored -> {}, ignored -> {});
        header.showColumns(true, true);
        SessionRowRenderer renderer = new SessionRowRenderer(header);
        SessionRow section = list.getModel().getElementAt(0);
        SessionRow link = list.getModel().getElementAt(1);
        java.awt.Component title = renderer.getListCellRendererComponent(list, section, 0, false, false);
        assert title.getFont().isBold();
        assert !title.getBackground().equals(list.getBackground());
        renderer.getListCellRendererComponent(list, section, 0, true, true);
        assert title.getBackground().equals(list.getSelectionBackground());
        for (boolean selected : new boolean[] {true, false}) {
            renderer.getListCellRendererComponent(list, link, 1, selected, selected);
            renderer.doLayout();
            javax.swing.JLabel name = (javax.swing.JLabel) renderer.getComponent(0);
            assert name.getInsets().left >= 16 && name.getInsets().left < 20;
            assert renderer.getComponent(1).getX() == header.name.getWidth();
        }
    }

    /** Exercise list moves against stored section order and verify persisted edits after reopening. */
    public static void main(String[] args) throws Exception {
        Path program = Files.createTempDirectory("link-order");
        Path file = program.resolve("order.xml");
        try {
            String xml = "<session version='2'><tab sort='NAME'><section name='First'>"
                    + "<link id='c' name='C' targetType='WEB'><target>https://example.org/?a&amp;b</target></link>"
                    + "<link id='b' name='B' targetType='APP'><target><executable>app</executable>"
                    + "<arg/><arg>two words</arg><workingDirectory>dir</workingDirectory></target></link>"
                    + "<link id='a' name='A' targetType='PATH'><target>path</target></link>"
                    + "</section><section name='Empty'/></tab><tab name='Other'/></session>";
            byte[] original = xml.getBytes(StandardCharsets.UTF_8);
            Files.write(file, original);
            try (SessionStore store = new SessionStore(file.getParent(), file, false)) {
                SessionEditor editor = new SessionEditor(store.initialTabs(), store::save);
                SwingUtilities.invokeAndWait(() -> {
                    JList<SessionRow> list = new JList<>(SessionRow.rows(editor.tabs().get(0)));
                    checkRowStyles(list);
                    checkSectionMoves(editor.tabs().get(0));
                    SessionTransferHandler handler = new SessionTransferHandler(list, editor, 0);
                    List<String> messages = new java.util.ArrayList<>();
                    editor.onChange(messages::add);
                    editor.onChange(message -> {
                        if (SwingUtilities.isEventDispatchThread()) {
                            list.setModel(SessionRow.rows(editor.tabs().get(0)));
                        }
                    });
                    list.setSelectedIndex(1);
                    assert list.getSelectedValue().link.id.equals("a");
                    assert !handler.move(list.getSelectedValuesList(), 2);
                    assert messages.isEmpty();
                    assert handler.move(list.getSelectedValuesList(), 4);
                    assert messages.equals(Collections.singletonList("Link A moved"));
                    assert editor.tabs().get(0).sort.equals("CUSTOM");
                    assert list.getSelectedIndex() == 3;
                    assert list.getSelectedValue().link.id.equals("a");
                });
                assert Arrays.equals(original, store.contents());
                editor.save();
                Tab ordered = SessionReader.read(new java.io.ByteArrayInputStream(store.contents())).get(0);
                assert ordered.sort.equals("CUSTOM");
                assert ordered.sections.get(0).links.get(0).id.equals("b");
                assert ordered.sections.get(0).links.get(1).id.equals("c");
                assert ordered.sections.get(0).links.get(2).id.equals("a");
                SwingUtilities.invokeAndWait(() -> {
                    JList<SessionRow> list = new JList<>(SessionRow.rows(editor.tabs().get(0)));
                    SessionTransferHandler handler = new SessionTransferHandler(list, editor, 0);
                    list.setSelectedIndices(new int[]{1, 3});
                    assert handler.move(list.getSelectedValuesList(), 5);
                });
                editor.save();
                List<Tab> reopened = SessionReader.read(new java.io.ByteArrayInputStream(store.contents()));
                assert reopened.get(1).name.equals("Other");
                assert reopened.get(0).sections.get(0).links.get(0).target.value.equals("https://example.org/?a&b");
                List<Link> moved = reopened.get(0).sections.get(1).links;
                assert moved.size() == 2 && moved.get(1).id.equals("a");
                ApplicationTarget app = (ApplicationTarget) moved.get(0).target;
                assert app.arguments.equals(Arrays.asList("", "two words"));
                assert app.workingDirectory.equals("dir");
                assert !editor.hasPendingChanges();
                editor.undoAll();
                assert editor.hasPendingChanges();
                editor.save();
                assert SessionReader.read(new java.io.ByteArrayInputStream(store.contents())).get(0).sections.get(1).links.isEmpty();
                checkEdits(editor, store);
                byte[] baseline = store.contents();
                editor.commands(0).renameTab("Pending");
                try {
                    Files.write(file, original);
                    throw new AssertionError("Allowed external changes");
                } catch (IOException expected) {
                    assert editor.hasPendingChanges();
                    assert Arrays.equals(baseline, store.contents());
                }
                editor.save();
                assert !editor.hasPendingChanges();
                assert SessionReader.read(new java.io.ByteArrayInputStream(store.contents())).get(0).name.equals("Pending");
            }
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(program.resolve("link-manager-transactions.db"));
            Files.delete(program);
        }
    }

    /** Exercises mixed revisions and verifies that undo crosses the last successful save. */
    private static void checkEdits(SessionEditor editor, SessionStore store) throws IOException {
        List<String> changes = new java.util.ArrayList<>();
        editor.onChange(changes::add);
        Section first = editor.tabs().get(0).sections.get(0);
        Link link = first.links.get(0);
        editor.commands(0).renameLink(first, link, link.name);
        assert changes.size() == 0 && !editor.canUndo();
        editor.commands(0).renameLink(first, link, "Renamed & edited");
        assert changes.size() == 1 && editor.hasPendingChanges();
        Section renamed = editor.tabs().get(0).sections.get(0);
        editor.commands(0).renameLink(renamed, renamed.links.get(0), link.name);
        assert !editor.hasPendingChanges();
        editor.undo();
        assert changes.get(2).equals("Undid \"Link Renamed & edited renamed to " + link.name + "\"");
        assert editor.hasPendingChanges();
        editor.commands(0).editLink(renamed, renamed.links.get(0), "Updated", new ApplicationTarget("new.exe",
                Arrays.asList("", "a & b", "  spaced  "), "new directory"));
        Section empty = editor.tabs().get(0).sections.get(1);
        Link added = new Link("new", "New", "CMD", " echo <x>\r\n ", Collections.emptyList(), null);
        boolean inserted = editor.commands(0).insert(empty, Collections.singletonList(added), null);
        assert inserted;
        editor.commands(0).deleteLinks(Arrays.asList(first.links.get(1), first.links.get(2)));
        editor.commands(0).renameTab("Edited");
        String rename = changes.get(changes.size() - 1);
        editor.save();
        assert !editor.hasPendingChanges();
        assert SessionReader.read(new java.io.ByteArrayInputStream(store.contents())).equals(editor.tabs());
        Tab tab = editor.tabs().get(0);
        assert tab.sections.get(0).links.size() == 1;
        assert tab.sections.get(0).links.get(0).name.equals("Updated");
        assert tab.sections.get(0).links.get(0).target.value.equals("new.exe");
        assert tab.sections.get(1).links.get(0).equals(added);
        editor.undo();
        assert changes.get(changes.size() - 1).equals("Undid \"" + rename + "\"");
        assert editor.hasPendingChanges();
        editor.undo();
        editor.redo();
        assert changes.get(changes.size() - 1).equals("Redid \"2 links deleted\"");
        assert editor.canRedo();
        editor.edit(tabs -> { });
        assert editor.canRedo();
        editor.redo();
        assert changes.get(changes.size() - 1).equals("Redid \"" + rename + "\"");
        assert !editor.hasPendingChanges() && !editor.canRedo();
        editor.undo();
        editor.commands(0).renameTab("Edited");
        assert !editor.canRedo() && !editor.hasPendingChanges();
        editor.edit(tabs -> tabs.remove(1));
        editor.save();
        assert SessionReader.read(new java.io.ByteArrayInputStream(store.contents())).size() == 1;
        editor.undoAll();
        assert !editor.canUndo() && editor.hasPendingChanges();
        editor.save();
        assert SessionReader.read(new java.io.ByteArrayInputStream(store.contents())).size() == 2;
    }
}
