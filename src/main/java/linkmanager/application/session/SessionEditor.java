package linkmanager.application.session;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Consumer;
import linkmanager.application.port.OperationEvents;
import linkmanager.model.SessionSnapshot;
import linkmanager.model.Tab;
import linkmanager.model.Section;

/**
 * Owns immutable session revisions. Edit and observe on the UI thread.
 * Only save runs on a worker, using a snapshot independent of ongoing edits.
 */
public final class SessionEditor {
    /** Persist exactly the confirmed revision or throw without advancing the baseline. */
    @FunctionalInterface
    public interface SaveAction {
        /** Persist the supplied revision. An IOException leaves the editor's saved baseline unchanged. */
        void save(List<Tab> snapshot, String generation, long revision) throws IOException;
    }

    /** Frozen state shared by confirmation and capture workers. Revision zero is the opening. */
    public static final class Revision {
        public final String generation;
        public final long number;
        public final List<Tab> tabs;

        private final SessionSnapshot contents;

        private Revision(String generation, long number, SessionSnapshot snapshot) {
            this.generation = generation;
            this.number = number;
            this.contents = snapshot;
            this.tabs = snapshot.tabs;
        }
    }

    private static final class HistoryEntry {
        final SessionSnapshot snapshot;
        final String description;

        HistoryEntry(SessionSnapshot snapshot, String description) {
            this.snapshot = snapshot;
            this.description = description;
        }
    }

    private final SaveAction persistence;
    private final SessionSnapshot opening;
    private final Deque<HistoryEntry> undoStack = new ArrayDeque<>();
    private final Deque<HistoryEntry> redoStack = new ArrayDeque<>();
    private final List<OperationEvents> listeners = new ArrayList<>();
    private volatile SessionSnapshot current;
    private volatile SessionSnapshot saved;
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
        current = saved = opening = new SessionSnapshot(tabs);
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
        return current.tabs;
    }

    /** Registers a synchronous callback for edits and history changes. */
    public void onChange(OperationEvents listener) {
        listeners.add(listener);
    }

    /** Disconnect the retired view and recovery scheduler after a switch. */
    public void detach() {
        listeners.clear();
        recovery = ignored -> { };
    }

    /** Compare content with the saved baseline so undo can clear the pending indicator. */
    public boolean hasPendingChanges() {
        return !current.equals(saved);
    }

    /** Report whether there is a prior snapshot to restore. */
    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    /** Report whether an undone snapshot is still available. */
    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    /** Description of the next undoable edit, or null when history is empty. */
    public String undoDescription() {
        return canUndo() ? undoStack.peek().description : null;
    }

    /** Description of the next redoable edit, or null when history is empty. */
    public String redoDescription() {
        return canRedo() ? redoStack.peek().description : null;
    }

    /** Applies one command to a private copy. No-ops and rejected edits leave history intact. */
    public boolean edit(Consumer<List<Tab>> command) {
        return edit("Session changed", command);
    }

    /** Apply one command to a draft. A rejected or unchanged draft leaves both history stacks intact. */
    boolean edit(String message, Consumer<List<Tab>> command) {
        List<Tab> draft = new ArrayList<>(current.tabs);
        command.accept(draft);
        if (draft.equals(current.tabs) && sameEntryOrder(draft, current.tabs)) {
            return false;
        }
        // Construct the snapshot before clearing redo so validation failures preserve history.
        SessionSnapshot next = new SessionSnapshot(draft);
        redoStack.clear();
        undoStack.push(new HistoryEntry(current, message));
        publish(message, next);
        return true;
    }

    /** Only called for equal saved contents. A swap of equal rows is undoable but needs no disk write. */
    private static boolean sameEntryOrder(List<Tab> left, List<Tab> right) {
        for (int t = 0; t < left.size(); t++) {
            Tab tab = left.get(t);
            if (tab == right.get(t)) continue;
            for (int s = 0; s < tab.sections.size(); s++) {
                Section section = tab.sections.get(s);
                Section previous = right.get(t).sections.get(s);
                if (section == previous) continue;
                for (int i = 0; i < section.links.size(); i++) {
                    if (!section.links.get(i).entryKey.equals(previous.links.get(i).entryKey)) return false;
                }
            }
        }
        return true;
    }

    /** Advance the revision before notifying recovery and presentation listeners. */
    private void publish(String message, SessionSnapshot next) {
        current = next;
        revision = new Revision(revision.generation, revision.number + 1, next);
        recovery.accept(revision);
        listeners.forEach(listener -> listener.publish(message));
    }

    /** Reverses one command, including an edit already saved. */
    public void undo() {
        restore(undoStack, redoStack, "Undid");
    }

    /** Reapply the most recently undone change without rerunning its command. */
    public void redo() {
        restore(redoStack, undoStack, "Redid");
    }

    /** Transfer one history step and publish the restored content under a fresh revision. */
    private void restore(Deque<HistoryEntry> from, Deque<HistoryEntry> to, String verb) {
        if (from.isEmpty()) return;
        HistoryEntry entry = from.pop();
        to.push(new HistoryEntry(current, entry.description));
        publish(verb + " \"" + entry.description + "\"", entry.snapshot);
    }

    /** Restores the opening snapshot without changing the saved baseline. */
    public void undoAll() {
        undoStack.clear();
        redoStack.clear();
        publish("Opening session restored", opening);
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
        if (!snapshot.contents.equals(saved)) {
            persistence.save(snapshot.tabs, snapshot.generation, snapshot.number);
            saved = snapshot.contents;
            savedRevision = snapshot.number;
            Revision latest = revision;
            if (latest.number > snapshot.number) {
                recovery.accept(latest);
            }
        }
    }

    /** Capture a tab and revision for one editing command. */
    public SessionEditCommands commands(int index) {
        return new SessionEditCommands(this, index);
    }
}
