package linkmanager.application.session;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.function.Consumer;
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

    private static final class UndoEntry {
        final List<Tab> before;
        final String description;

        UndoEntry(List<Tab> before, String description) {
            this.before = before;
            this.description = description;
        }
    }

    private final SaveAction persistence;
    private final List<Tab> opening;
    private final Deque<UndoEntry> history = new ArrayDeque<>();
    private final List<Consumer<String>> listeners = new ArrayList<>();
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
    public void onChange(Consumer<String> listener) {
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
        return edit("Session changed", command);
    }

    boolean edit(String message, Consumer<List<Tab>> command) {
        List<Tab> draft = new ArrayList<>(current);
        command.accept(draft);
        if (draft.isEmpty() || draft.contains(null)) {
            throw new IllegalArgumentException("A session requires at least one valid tab.");
        }
        if (draft.equals(current)) {
            return false;
        }
        history.push(new UndoEntry(current, message));
        publish(message, Collections.unmodifiableList(new ArrayList<>(draft)));
        return true;
    }

    private void publish(String message, List<Tab> next) {
        current = next;
        revision = new Revision(revision.generation, revision.number + 1, next);
        recovery.accept(revision);
        listeners.forEach(listener -> listener.accept(message));
    }

    /** Reverses one command, including an edit already saved. */
    public void undo() {
        if (canUndo()) {
            UndoEntry entry = history.pop();
            publish("Undid \"" + entry.description + "\"", entry.before);
        }
    }

    /** Restores the opening snapshot without changing the saved baseline. */
    public void undoAll() {
        history.clear();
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

    /** Capture a tab and revision for one editing command. */
    public SessionEditCommands commands(int index) {
        return new SessionEditCommands(this, index);
    }
}
