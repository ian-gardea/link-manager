package linkmanager.application.session;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import linkmanager.model.Link;
import linkmanager.model.Section;
import linkmanager.model.Tab;

/**
 * Owns immutable session revisions. Edit and observe on the UI thread.
 * Only save runs on a worker, using a snapshot independent of ongoing edits.
 */
public final class SessionEditor {
    /** Persist exactly the confirmed revision or throw without advancing the baseline. */
    @FunctionalInterface
    public interface SaveAction {
        void save(List<Tab> snapshot, String generation, long revision) throws IOException;
    }

    /** Frozen state shared by confirmation and capture workers. Revision zero is the opening. */
    public static final class Revision {
        public final String generation;
        public final long number;
        public final List<Tab> tabs;

        private Revision(String generation, long number, List<Tab> tabs) {
            this.generation = generation;
            this.number = number;
            this.tabs = tabs;
        }
    }

    private final SaveAction persistence;
    private final List<Tab> opening;
    private final Deque<List<Tab>> history = new ArrayDeque<>();
    private final List<Runnable> listeners = new ArrayList<>();
    private volatile List<Tab> current;
    private volatile List<Tab> saved;
    private volatile Revision revision;
    private volatile Consumer<Revision> recovery = ignored -> { };
    private long savedRevision;

    /** Starts clean at the opening snapshot. */
    public SessionEditor(List<Tab> tabs, SaveAction persistence) {
        this(tabs, persistence, java.util.UUID.randomUUID().toString());
    }

    /** Adopt the generation already committed with a destination write. */
    SessionEditor(List<Tab> tabs, SaveAction persistence, String generation) {
        this.persistence = persistence;
        current = saved = opening = Collections.unmodifiableList(new ArrayList<>(tabs));
        revision = new Revision(generation, 0, current);
    }

    /** Register before publishing the editor. Callback only queues work and can run on either thread. */
    void onRevision(Consumer<Revision> recovery) {
        this.recovery = recovery;
    }

    /** Snapshot the exact revision to which a confirmation applies. */
    public Revision revision() {
        return revision;
    }

    /** Returns an immutable snapshot in manual order. */
    public List<Tab> tabs() {
        return current;
    }

    /** Registers a synchronous callback for edits and undo operations. */
    public void onChange(Runnable listener) {
        listeners.add(listener);
    }

    /** Disconnect the retired view and recovery scheduler after a switch. */
    public void detach() {
        listeners.clear();
        recovery = ignored -> { };
    }

    public boolean hasPendingChanges() {
        return !current.equals(saved);
    }

    public boolean canUndo() {
        return !history.isEmpty();
    }

    /** Applies one command to a private copy. No-ops and rejected edits leave history intact. */
    public boolean edit(Consumer<List<Tab>> command) {
        List<Tab> draft = new ArrayList<>(current);
        command.accept(draft);
        if (draft.isEmpty() || draft.contains(null)) {
            throw new IllegalArgumentException("A session requires at least one valid tab.");
        }
        if (draft.equals(current)) {
            return false;
        }
        history.push(current);
        publish(Collections.unmodifiableList(new ArrayList<>(draft)));
        return true;
    }

    private void publish(List<Tab> next) {
        current = next;
        revision = new Revision(revision.generation, revision.number + 1, next);
        recovery.accept(revision);
        listeners.forEach(Runnable::run);
    }

    /** Reverses one command, including an edit already saved. */
    public void undo() {
        if (canUndo()) {
            publish(history.pop());
        }
    }

    /** Restores the opening snapshot without changing the saved baseline. */
    public void undoAll() {
        history.clear();
        publish(opening);
    }

    /** Advances the baseline only after successful persistence. Throws IOException on failure. */
    public synchronized void save() throws IOException {
        save(revision);
    }

    /** Persist a snapshot frozen on the UI thread. Later edits remain pending. */
    public synchronized void save(Revision snapshot) throws IOException {
        if (!snapshot.generation.equals(revision.generation) || snapshot.number < savedRevision) {
            throw new IOException("The confirmed revision is no longer current.");
        }
        if (!snapshot.tabs.equals(saved)) {
            persistence.save(snapshot.tabs, snapshot.generation, snapshot.number);
            saved = snapshot.tabs;
            savedRevision = snapshot.number;
            Revision latest = revision;
            if (latest.number > snapshot.number) {
                recovery.accept(latest);
            }
        }
    }

    /** Renaming a tab explicitly turns off automatic naming. */
    public void renameTab(int index, String name) {
        Tab tab = current.get(index);
        edit(tabs -> tabs.set(index, new Tab(tab.id, SessionEdits.name(name), false, tab.sort, tab.sections)));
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
    public boolean editSection(int index, Section section, UnaryOperator<Section> operation) {
        Tab tab = current.get(index);
        List<Section> sections = new ArrayList<>(tab.sections);
        int position = locate(sections, section, item -> item.id);
        sections.set(position, operation.apply(sections.get(position)));
        return edit(tabs -> tabs.set(index, new Tab(tab.id, tab.name, tab.automaticName, tab.sort, sections)));
    }

    /** Replaces a link in place, preserving its identity and manual position. */
    private void updateLink(int index, Section section, Link link, UnaryOperator<Link> change) {
        editSection(index, section, original -> {
            List<Link> links = new ArrayList<>(original.links);
            int position = locate(links, link, item -> item.id);
            links.set(position, change.apply(links.get(position)));
            return new Section(original.id, original.name, links);
        });
    }

    /** Renames a link without changing any target fields. */
    public void renameLink(int index, Section section, Link link, String name) {
        updateLink(index, section, link, old -> new Link(old.id, SessionEdits.name(name), old.targetType, old.target,
                old.arguments, old.workingDirectory));
    }

    /** Replaces all target fields, including APP arguments and the optional working directory. */
    public void updateLinkTarget(int index, Section section, Link link, String type, String target,
            List<String> arguments, String directory) {
        updateLink(index, section, link, old -> SessionEdits.validate(
                new Link(old.id, old.name, type, target, arguments, directory)));
    }

    /** Inserts at a manual position, leaving the tab's display sort unchanged. */
    public void addLink(int index, Section section, int position, Link link) {
        editSection(index, section, original -> {
            List<Link> links = new ArrayList<>(original.links);
            links.add(position, SessionEdits.validate(link));
            return new Section(original.id, original.name, links);
        });
    }

    /** Removes a selection spanning multiple sections in one revision. */
    public void deleteLinks(int index, List<Link> selection) {
        Tab tab = current.get(index);
        List<Section> sections = new ArrayList<>();
        for (Section section : tab.sections) {
            List<Link> links = new ArrayList<>(section.links);
            sections.add(links.removeAll(selection) ? new Section(section.id, section.name, links) : section);
        }
        edit(tabs -> tabs.set(index, new Tab(tab.id, tab.name, tab.automaticName, tab.sort, sections)));
    }

    /** Derives display order without changing the saved manual sequence. */
    public static List<Link> visibleLinks(Tab tab, Section section) {
        List<Link> links = new ArrayList<>(section.links);
        Comparator<Link> name = Comparator.comparing(link -> link.name, String.CASE_INSENSITIVE_ORDER);
        if ("NAME".equals(tab.sort)) {
            links.sort(name);
        } else if ("TYPE".equals(tab.sort)) {
            List<String> types = Arrays.asList("PATH", "WEB", "APP", "CMD");
            links.sort(Comparator.comparingInt((Link link) -> types.indexOf(link.targetType)).thenComparing(name));
        }
        return links;
    }

    /** Moves links in visible selection order after the anchor, or first if the anchor is null. */
    public boolean moveLinks(int index, List<Link> moving, Section destination, Link anchor) {
        Tab tab = current.get(index);
        if (moving.isEmpty() || tab.sections.stream().noneMatch(section -> section == destination)
                || (anchor != null && !destination.links.contains(anchor))) {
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
        boolean within = destination.links.containsAll(moving);
        List<Section> sections = new ArrayList<>();
        for (Section section : tab.sections) {
            List<Link> links = new ArrayList<>(section.links);
            if (section == destination) {
                List<Link> before = within ? visibleLinks(tab, section) : section.links;
                int gap = anchor == null ? 0 : before.indexOf(anchor) + 1;
                links.clear();
                links.addAll(before.subList(0, gap));
                links.removeAll(selected);
                links.addAll(moving);
                for (Link link : before.subList(gap, before.size())) {
                    if (!selected.contains(link)) {
                        links.add(link);
                    }
                }
                if (within && links.equals(before)) {
                    return false;
                }
            } else {
                links.removeAll(selected);
            }
            sections.add(links.equals(section.links) ? section : new Section(section.id, section.name, links));
        }
        Tab updated = new Tab(tab.id, tab.name, tab.automaticName, within ? "CUSTOM" : tab.sort, sections);
        return edit(tabs -> tabs.set(index, updated));
    }
}
