package linkmanager.application.session;

import java.util.*;
import linkmanager.model.*;

/** Manual-order operations on a captured revision. Each command publishes at most once. */
public final class SessionEdits {
    private final SessionEditor editor;
    private final SessionEditor.Revision revision;
    private final int index;
    private final Tab tab;
    private final List<Object> rows = new ArrayList<>();

    /** Capture the destination before a prompt or asynchronous drop. */
    public SessionEdits(SessionEditor editor, int index) {
        this.editor = editor;
        revision = editor.revision();
        this.index = index;
        tab = revision.tabs.get(index);
        for (Section section : tab.sections) {
            rows.add(section);
            rows.addAll(section.links);
        }
    }

    /** Locate by reference even in older sessions with unnamed, identical tabs. */
    public static int indexOf(List<Tab> tabs, Tab selected) {
        for (int i = 0; i < tabs.size(); i++) if (tabs.get(i) == selected) return i;
        throw new IllegalArgumentException("Tab is no longer available.");
    }

    private boolean apply(java.util.function.Consumer<List<Tab>> change) {
        return revision == editor.revision() && editor.edit(change);
    }

    private static String id() {
        return UUID.randomUUID().toString();
    }

    /** Reject characters that cannot survive XML 1.0 serialization. */
    public static String literal(String value) {
        if (value.codePoints().anyMatch(c -> c < 32 && c != 9 && c != 10 && c != 13
                || c >= 0xd800 && c <= 0xdfff || c == 65534 || c == 65535)) {
            throw new IllegalArgumentException("Remove invalid XML characters.");
        }
        return value;
    }

    /** Preserve all nonblank display text verbatim. */
    public static String name(String value) {
        if (value.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c))) {
            throw new IllegalArgumentException("Enter a nonblank name or target.");
        }
        return literal(value);
    }

    /** Check syntax only, without resolving or probing the destination. */
    public static Link validate(Link link) {
        name(link.name);
        String target = name(link.target);
        if (!"APP".equals(link.targetType) && (!link.arguments.isEmpty() || link.workingDirectory != null)) {
            throw new IllegalArgumentException("Only applications have arguments and a working directory.");
        }
        switch (link.targetType) {
            case "WEB":
                java.net.URI uri = java.net.URI.create(target);
                if (uri.getHost() == null || !("http".equalsIgnoreCase(uri.getScheme())
                        || "https".equalsIgnoreCase(uri.getScheme())) || uri.getPort() > 65535) {
                    throw new IllegalArgumentException("Enter an HTTP or HTTPS address with a host.");
                }
                break;
            case "APP":
                link.arguments.forEach(SessionEdits::literal);
                if (link.workingDirectory != null) java.nio.file.Paths.get(name(link.workingDirectory));
                java.nio.file.Paths.get(target);
                break;
            case "PATH": java.nio.file.Paths.get(target); break;
            case "CMD": break;
            default: throw new IllegalArgumentException("Unknown target type.");
        }
        return link;
    }

    private static Tab blank(String title) {
        return new Tab(id(), title, true, "CUSTOM", Collections.emptyList());
    }

    /** Insert at the requested gap using the first unused generated name. */
    public boolean addTab(int gap) {
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        revision.tabs.forEach(t -> names.add(t.name));
        int n = 1;
        while (names.contains("Tab " + n)) n++;
        Tab added = blank("Tab " + n);
        return apply(tabs -> tabs.add(gap, added));
    }

    /** Restore the blank layout atomically on final deletion. */
    public boolean deleteTab() {
        return apply(tabs -> {
            tabs.remove(index);
            if (tabs.isEmpty()) tabs.add(blank("Default"));
        });
    }

    /** Change projection without touching stored order. */
    public boolean sort(String mode) {
        if (!mode.matches("CUSTOM|NAME|TYPE")) return false;
        return apply(tabs -> tabs.set(index, new Tab(tab.id, tab.name, tab.automaticName, mode, tab.sections)));
    }

    /** Remove all contents while retaining tab metadata. */
    public boolean clear() {
        return replace(Collections.emptyList(), null);
    }

    /** Rebuild memberships after moving or removing headers, repairing leading orphans. */
    private boolean replace(List<Object> sequence, String folder) {
        List<Section> sections = new ArrayList<>();
        Section header = null;
        List<Link> links = new ArrayList<>();
        for (Object item : sequence) {
            if (item instanceof Section) {
                if (header != null) sections.add(new Section(header.id, header.name, links));
                header = (Section) item;
                links.clear();
            } else {
                if (header == null) header = new Section(id(), "Default", Collections.emptyList());
                links.add((Link) item);
            }
        }
        if (header != null) sections.add(new Section(header.id, header.name, links));
        boolean rename = folder != null && tab.automaticName && tab.sections.isEmpty();
        return apply(tabs -> tabs.set(index, new Tab(tab.id, rename ? name(folder) : tab.name,
                !rename && tab.automaticName, tab.sort, sections)));
    }

    private int gap(Object anchor) {
        if (anchor == null) return rows.size();
        for (int i = 0; i < rows.size(); i++) if (rows.get(i) == anchor) return i + 1;
        throw new IllegalArgumentException("Selection has changed.");
    }

    /** Split after a manual anchor, or append when absent. */
    public boolean addSection(Object anchor, String title) {
        rows.add(gap(anchor), new Section(id(), name(title), Collections.emptyList()));
        return replace(rows, null);
    }

    /** Insert a new link or one ordered folder batch after the anchor. */
    public boolean insert(Object anchor, List<Link> links, String folder) {
        if (links.isEmpty()) return false;
        links.forEach(SessionEdits::validate);
        rows.addAll(gap(anchor), links);
        return replace(rows, folder);
    }

    /** Move just one header to the gap following the visible predecessor. */
    public boolean boundary(Section header, Object anchor, boolean first) {
        if (header == anchor) return false;
        int old = gap(header) - 1;
        rows.remove(old);
        rows.add(first ? 0 : gap(anchor), header);
        return replace(rows, null);
    }

    /** Delete using original memberships before any sections are rebuilt. */
    public boolean deleteSections(List<Section> selected, boolean merge) {
        Set<Object> removed = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Section section : selected) {
            gap(section);
            removed.add(section);
            if (!merge) removed.addAll(section.links);
        }
        rows.removeAll(removed);
        return replace(rows, null);
    }

    /** Append in source display order to a section or the destination tab's end. */
    public boolean move(List<Link> links, int destination, Section section) {
        if (destination == index || links.isEmpty()) return false;
        Set<Link> selected = Collections.newSetFromMap(new IdentityHashMap<>());
        selected.addAll(links);
        Set<Object> available = Collections.newSetFromMap(new IdentityHashMap<>());
        available.addAll(rows);
        if (selected.size() != links.size() || !available.containsAll(selected)) return false;
        Tab target = revision.tabs.get(destination);
        List<Section> sections = new ArrayList<>(target.sections);
        if (sections.isEmpty()) sections.add(new Section(id(), "Default", Collections.emptyList()));
        int pos = sections.size() - 1;
        while (section != null && pos >= 0 && sections.get(pos) != section) pos--;
        if (pos < 0) return false;
        Section end = sections.get(pos);
        List<Link> appended = new ArrayList<>(end.links);
        appended.addAll(links);
        sections.set(pos, new Section(end.id, end.name, appended));
        List<Section> source = new ArrayList<>();
        for (Section old : tab.sections) {
            List<Link> kept = new ArrayList<>(old.links);
            kept.removeAll(selected);
            source.add(new Section(old.id, old.name, kept));
        }
        return apply(tabs -> {
            tabs.set(index, new Tab(tab.id, tab.name, tab.automaticName, tab.sort, source));
            tabs.set(destination, new Tab(target.id, target.name, target.automaticName, target.sort, sections));
        });
    }
}
