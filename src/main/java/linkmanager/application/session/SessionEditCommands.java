package linkmanager.application.session;

import java.util.*;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import linkmanager.model.*;
import linkmanager.model.target.LinkTarget;

/** Tab, section and link operations on a captured revision. Each command publishes at most once. */
public final class SessionEditCommands {
    private final SessionEditor editor;
    private final SessionEditor.Revision revision;
    private final int index;
    private final Tab tab;
    private List<Object> rows;

    /** Capture the destination before a prompt or asynchronous drop. */
    SessionEditCommands(SessionEditor editor, int index) {
        this.editor = editor;
        revision = editor.revision();
        this.index = index;
        tab = revision.tabs.get(index);
    }

    /** Flatten section headers and their links once, in stored order, for this command's draft. */
    private List<Object> rows() {
        if (rows != null) return rows;
        rows = new ArrayList<>();
        for (Section section : tab.sections) {
            rows.add(section);
            rows.addAll(section.links);
        }
        return rows;
    }

    /** Locate by reference even in older sessions with unnamed, identical tabs. */
    public static int indexOf(List<Tab> tabs, Tab selected) {
        for (int i = 0; i < tabs.size(); i++) if (tabs.get(i) == selected) return i;
        throw new IllegalArgumentException("Tab is no longer available.");
    }

    /** Identify a single link by name and summarize a batch by count for undo history. */
    private static String linkLabel(List<Link> links) {
        return links.size() == 1 ? "Link " + links.get(0).name : links.size() + " links";
    }

    /** Reject stale dialogs and delayed imports before applying their indices to a newer revision. */
    private boolean apply(String message, java.util.function.Consumer<List<Tab>> change) {
        return revision == editor.revision() && editor.edit(message, change);
    }

    /** Allocate an independent identity even when the new entry duplicates existing content. */
    private static String id() {
        return UUID.randomUUID().toString();
    }

    /** Start with manual ordering so the first insertion retains its chosen position. */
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
        return apply("Tab " + added.name + " added", tabs -> tabs.add(gap, added));
    }

    /** Restore the blank layout atomically on final deletion. */
    public boolean deleteTab() {
        return apply("Tab " + tab.name + " deleted", tabs -> {
            tabs.remove(index);
            if (tabs.isEmpty()) tabs.add(blank("Default"));
        });
    }

    /** Change projection without touching stored order. */
    public boolean sort(String mode) {
        if (!mode.matches("CUSTOM|NAME|TYPE|TARGET")) return false;
        return apply("Tab " + tab.name + " sorted by " + mode.toLowerCase(Locale.ROOT) + " order",
                tabs -> tabs.set(index, tab.withSort(mode)));
    }

    /** Remove all contents while retaining tab metadata. */
    public boolean clear() {
        return replace(Collections.emptyList(), null, "Tab " + tab.name + " cleared");
    }

    /** Rebuild memberships after moving or removing headers, repairing leading orphans. */
    private boolean replace(List<Object> sequence, String folder, String message) {
        List<Section> sections = new ArrayList<>();
        Section header = null;
        List<Link> links = new ArrayList<>();
        for (Object item : sequence) {
            if (item instanceof Section) {
                if (header != null) sections.add(header.withLinks(links));
                header = (Section) item;
                links.clear();
            } else {
                if (header == null) header = new Section(id(), "Default", Collections.emptyList());
                links.add((Link) item);
            }
        }
        if (header != null) sections.add(header.withLinks(links));
        boolean rename = folder != null && tab.automaticName && tab.sections.isEmpty();
        Tab updated = tab.withSections(sections);
        return apply(message, tabs -> tabs.set(index, rename ? updated.withName(SessionValidator.name(folder)) : updated));
    }

    /** Return the insertion point after the exact anchor, or the end for a null anchor. */
    private int gap(Object anchor) {
        if (anchor == null) return rows().size();
        for (int i = 0; i < rows().size(); i++) if (rows().get(i) == anchor) return i + 1;
        throw new IllegalArgumentException("Selection has changed.");
    }

    /** Split after a manual anchor, or append when absent. */
    public boolean addSection(Object anchor, String title) {
        rows().add(gap(anchor), new Section(id(), SessionValidator.name(title), Collections.emptyList()));
        return replace(rows(), null, "Section " + title + " added");
    }

    /** Insert a new link or one ordered folder batch after the anchor. */
    public boolean insert(Object anchor, List<Link> links, String folder) {
        if (links.isEmpty()) return false;
        links.forEach(SessionValidator::validate);
        rows().addAll(gap(anchor), links);
        return replace(rows(), folder, linkLabel(links) + (folder == null ? " added" : " imported from " + folder));
    }

    /** Move an intact section before another section, or to the end for a null destination. */
    public boolean moveSection(Section source, Section before) {
        List<Section> sections = new ArrayList<>(tab.sections);
        int from = -1;
        int to = before == null ? sections.size() : -1;
        for (int i = 0; i < sections.size(); i++) {
            if (sections.get(i) == source) from = i;
            if (sections.get(i) == before) to = i;
        }
        if (from < 0 || to < 0 || to == from || to == from + 1) return false;
        sections.remove(from);
        sections.add(to > from ? to - 1 : to, source);
        return apply("Section " + source.name + " moved", tabs -> tabs.set(index, tab.withSections(sections)));
    }

    /** Delete using original memberships before any sections are rebuilt. */
    public boolean deleteSections(List<Section> selected, boolean merge) {
        Set<Object> removed = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Section section : selected) {
            gap(section);
            removed.add(section);
            if (!merge) removed.addAll(section.links);
        }
        rows().removeAll(removed);
        String label = selected.size() == 1 ? "Section " + selected.get(0).name : selected.size() + " sections";
        return replace(rows(), null, label + (merge ? " deleted and links merged" : " deleted with links"));
    }

    /** Append in source display order to a section or the destination tab's end. */
    public boolean move(List<Link> links, int destination, Section section) {
        if (destination == index || links.isEmpty()) return false;
        Set<Link> selected = Collections.newSetFromMap(new IdentityHashMap<>());
        selected.addAll(links);
        Set<Object> available = Collections.newSetFromMap(new IdentityHashMap<>());
        available.addAll(rows());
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
        sections.set(pos, end.withLinks(appended));
        List<Section> source = new ArrayList<>();
        for (Section old : tab.sections) {
            List<Link> kept = new ArrayList<>(old.links);
            kept.removeAll(selected);
            source.add(old.withLinks(kept));
        }
        return apply(linkLabel(links) + " moved to tab " + target.name, tabs -> {
            tabs.set(index, tab.withSections(source));
            tabs.set(destination, target.withSections(sections));
        });
    }

    /** Renaming a tab explicitly turns off automatic naming. */
    public void renameTab(String name) {
        apply("Tab " + tab.name + " renamed to " + name,
                tabs -> tabs.set(index, tab.withName(SessionValidator.name(name))));
    }

    /** Resolve retained references by stable ID after intervening edits. Older files can lack IDs. */
    private static <T> int locate(List<T> items, T selected, Function<T, String> id) {
        String key = id.apply(selected);
        for (int i = 0; i < items.size(); i++) {
            T item = items.get(i);
            if (item == selected || (!key.isEmpty() && key.equals(id.apply(item)))) {
                return i;
            }
        }
        throw new IllegalArgumentException("The selected item is no longer available.");
    }

    /** Applies a section operation as a single undoable edit. */
    public void renameSection(Section section, String name) {
        editSection(section, "Section " + section.name + " renamed to " + name,
                old -> new Section(old.id, SessionValidator.name(name), old.links));
    }

    /** Apply a section transformation to the captured tab as a single undoable change. */
    private void editSection(Section section, String message, UnaryOperator<Section> operation) {
        List<Section> sections = new ArrayList<>(tab.sections);
        int position = locate(sections, section, item -> item.id);
        sections.set(position, operation.apply(sections.get(position)));
        apply(message, tabs -> tabs.set(index, tab.withSections(sections)));
    }

    /** Replaces a link in place, preserving its identity and manual position. */
    private void updateLink(Section section, Link link, String message, UnaryOperator<Link> change) {
        editSection(section, message, original -> {
            List<Link> links = new ArrayList<>(original.links);
            int position = locate(links, link, item -> item.id);
            links.set(position, change.apply(links.get(position)));
            return original.withLinks(links);
        });
    }

    /** Renames a link without changing any target fields. */
    public void renameLink(Section section, Link link, String name) {
        updateLink(section, link, "Link " + link.name + " renamed to " + name,
                old -> old.revised(SessionValidator.name(name), old.target));
    }

    /** Save the name and complete target together in one history entry. */
    public void editLink(Section section, Link link, String name, LinkTarget target) {
        updateLink(section, link, "Edited link " + link.name, old -> SessionValidator.validate(
                old.revised(name, target)));
    }

    /** Removes a selection spanning multiple sections in one revision. */
    public void deleteLinks(List<Link> selection) {
        Set<Link> selected = Collections.newSetFromMap(new IdentityHashMap<>());
        selected.addAll(selection);
        List<Section> sections = new ArrayList<>();
        for (Section section : tab.sections) {
            List<Link> links = new ArrayList<>(section.links);
            sections.add(links.removeAll(selected) ? section.withLinks(links) : section);
        }
        apply(linkLabel(selection) + " deleted", tabs -> tabs.set(index, tab.withSections(sections)));
    }

    /** Equal anonymous rows still have independent launch state. Compare their positions by identity. */
    private static boolean sameRows(List<Link> left, List<Link> right) {
        if (left.size() != right.size()) return false;
        for (int i = 0; i < left.size(); i++) if (left.get(i) != right.get(i)) return false;
        return true;
    }

    /** Moves links in visible selection order after the anchor, or first if the anchor is null. */
    public boolean moveLinks(List<Link> moving, Section destination, Link anchor) {
        if (moving.isEmpty() || tab.sections.stream().noneMatch(section -> section == destination)) {
            return false;
        }
        Set<Link> selected = Collections.newSetFromMap(new IdentityHashMap<>());
        selected.addAll(moving);
        Set<Link> available = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Section section : tab.sections) {
            available.addAll(section.links);
        }
        if (selected.size() != moving.size() || !available.containsAll(selected)) {
            return false;
        }
        Set<Link> residents = Collections.newSetFromMap(new IdentityHashMap<>());
        residents.addAll(destination.links);
        boolean within = residents.containsAll(selected);
        List<Section> sections = new ArrayList<>();
        for (Section section : tab.sections) {
            List<Link> links = new ArrayList<>(section.links);
            if (section == destination) {
                List<Link> before = within ? LinkProjection.visibleLinks(tab, section) : section.links;
                int gap = 0;
                if (anchor != null) {
                    while (gap < before.size() && before.get(gap) != anchor) gap++;
                    if (gap == before.size()) return false;
                    gap++;
                }
                links.clear();
                links.addAll(before.subList(0, gap));
                links.removeAll(selected);
                links.addAll(moving);
                for (Link link : before.subList(gap, before.size())) {
                    if (!selected.contains(link)) {
                        links.add(link);
                    }
                }
                if (within && sameRows(links, before)) {
                    return false;
                }
            } else {
                links.removeAll(selected);
            }
            sections.add(sameRows(links, section.links) ? section : section.withLinks(links));
        }
        Tab updated = new Tab(tab.id, tab.name, tab.automaticName, within ? "CUSTOM" : tab.sort, sections);
        return apply(linkLabel(moving) + " moved" + (within ? "" : " to section " + destination.name),
                tabs -> tabs.set(index, updated));
    }
}
