package linkmanager.application.session;

import java.util.*;
import linkmanager.model.*;
import static linkmanager.model.SessionFixtures.*;

/** Check editing and history independently of Swing, XML and Windows. */
public final class SessionEditingCheck {
    @FunctionalInterface
    public interface Verify {
        void accept(List<Tab> tabs) throws Exception;
    }

    private final Verify verify;

    /** Saving and invalid input preserve Redo. A successful branch replaces it. */
    private void historyBranch() throws Exception {
        List<Tab> opening = Collections.singletonList(
                new Tab("tab", "Default", true, "CUSTOM", Collections.emptyList()));
        List<List<Tab>> writes = new ArrayList<>();
        SessionEditor editor = new SessionEditor(opening, (tabs, generation, revision) -> writes.add(tabs));
        editor.commands(0).renameTab("Saved");
        editor.commands(0).renameTab("Later");
        editor.undo();
        editor.save();
        assert writes.size() == 1 && writes.get(0).get(0).name.equals("Saved");
        verify.accept(writes.get(0));
        assert editor.canUndo() && editor.canRedo() && !editor.hasPendingChanges();
        String preview = editor.redoDescription();
        try {
            editor.commands(0).addSection(null, "  ");
            throw new AssertionError("Accepted an empty section name");
        } catch (IllegalArgumentException expected) {
            assert preview != null && preview.equals(editor.redoDescription());
        }
        editor.redo();
        assert editor.tabs().get(0).name.equals("Later") && editor.hasPendingChanges();
        editor.undo();
        assert !editor.hasPendingChanges();
        editor.commands(0).renameTab("Branch");
        assert !editor.canRedo() && editor.redoDescription() == null;
        editor.undoAll();
        assert editor.tabs().equals(opening) && editor.hasPendingChanges();
        assert !editor.canUndo() && !editor.canRedo();
        assert writes.size() == 1 && writes.get(0).get(0).name.equals("Saved");
    }

    private SessionEditingCheck(Verify verify) {
        this.verify = verify;
    }

    /** Reuse the same edits to check each persisted representation in the XML suite. */
    public static void run(Verify verify, List<Link> batch) throws Exception {
        SessionEditingCheck suite = new SessionEditingCheck(verify);
        suite.anonymousEntries();
        suite.historyBranch();
        suite.exercise(batch);
    }

    /** Equal saved values may belong to different rows and launch guards, even across sections. */
    private void anonymousEntries() throws Exception {
        Link a = link("", "A"), b = link("", "B"), twin = link("", "A"), d = link("", "D");
        Link other = link("", "A");
        Section first = new Section("s1", "First", Arrays.asList(a, b, twin, d));
        Section second = new Section("s2", "Second", Collections.singletonList(other));
        Tab tab = new Tab("t", "Tab", false, "CUSTOM", Arrays.asList(first, second));
        SessionEditor editor = new SessionEditor(Collections.singletonList(tab), (tabs,g,r) -> {});
        check(editor, () -> {
            editor.commands(0).deleteLinks(Collections.singletonList(a));
            List<Section> result = editor.tabs().get(0).sections;
            assert result.get(0).links.size() == 3 && result.get(0).links.get(1) == twin;
            assert result.get(1).links.get(0) == other;
        });
        check(editor, () -> {
            editor.commands(0).deleteLinks(Arrays.asList(twin, other));
            assert editor.tabs().get(0).sections.get(0).links.get(0) == a;
            assert editor.tabs().get(0).sections.get(1).links.isEmpty();
        });
        assert !editor.commands(0).moveLinks(Collections.singletonList(d), first, twin);
        assert !editor.commands(0).moveLinks(Collections.singletonList(d), first, other);
        check(editor, () -> {
            editor.commands(0).moveLinks(Collections.singletonList(b), first, twin);
            assert editor.tabs().get(0).sections.get(0).links.get(2) == b;
        });
        Section pair = first.withLinks(Arrays.asList(a, twin));
        SessionEditor equal = new SessionEditor(Collections.singletonList(
                tab.withSections(Collections.singletonList(pair))), (tabs,g,r) -> {});
        assert equal.commands(0).moveLinks(Collections.singletonList(a), pair, twin);
        assert equal.tabs().get(0).sections.get(0).links.get(0) == twin && !equal.hasPendingChanges();
        equal.undo();
        assert equal.tabs().get(0).sections.get(0).links.get(0) == a;
        equal.redo();
        assert equal.tabs().get(0).sections.get(0).links.get(0) == twin;
        SessionEditor sorted = new SessionEditor(Collections.singletonList(tab.withSort("NAME")), (tabs,g,r) -> {});
        check(sorted, () -> {
            sorted.commands(0).moveLinks(second.links, first, b);
            Tab result = sorted.tabs().get(0);
            assert result.sort.equals("NAME") && result.sections.get(0).links.get(2) == other;
        });
    }

    /** Run the editing scenarios independently of file persistence. */
    public static void main(String[] args) throws Exception {
        run(tabs -> { }, Arrays.asList(link("a", "first"), link("b", "second")));
        System.out.println("Session editing passed");
    }

    /** Verify a single publication, round-trip through history and restore the preceding snapshot. */
    private void check(SessionEditor editor, Runnable command) throws Exception {
        SessionEditor.Revision before = editor.revision();
        command.run();
        assert editor.revision().number == before.number + 1;
        assert editor.hasPendingChanges();
        verify.accept(editor.tabs());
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

    /** Exercise batch changes, history and stale commands against the shared model fixture. */
    private void exercise(List<Link> batch) throws Exception {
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
        check(e, () -> e.commands(0).moveSection(sections.get(1), first));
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
        check(e, () -> e.commands(0).sort("TARGET"));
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
            check(e, () -> e.commands(0).editLink(first, one, target.name, target.target));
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
}
