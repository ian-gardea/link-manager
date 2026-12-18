package linkmanager.application.session;

import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Consumer;
import linkmanager.storage.recovery.RecoveryOwner;
import linkmanager.storage.recovery.RecoveryStore;
import linkmanager.storage.session.SessionStore;

/** Coordinates owned sessions on a serialized worker. Resolve pending-edit prompts before switching. */
public final class SessionManager implements AutoCloseable {
    private final Path program;
    private SessionStore active;
    private SessionEditor editor;
    private Path path;
    private final RecoveryStore recovery;
    private RecoveryOwner owner;
    private CaptureWorker worker;
    private volatile Consumer<String> notifications = System.err::println;

    /** Use the launcher directory for settings and rollback data throughout this instance. */
    public SessionManager(Path program) {
        this.program = program;
        recovery = new RecoveryStore(program);
    }

    /** Open an existing alternative and remember it only after ownership and validation succeed. */
    public void open(Path selected) throws IOException {
        if (!selected.isAbsolute()) {
            throw new IOException("Select an absolute session path: " + selected);
        }
        if (active != null && active.owns(selected)) {
            SessionEditor reopened = new SessionEditor(active.reload(), active::save);
            attach(active, reopened, selected, true);
            editor = reopened;
            path = selected;
            return;
        }
        activate(selected, false, true);
    }

    /** Keep the former owner and edits intact until candidate preparation succeeds. */
    void activate(Path selected, boolean create, boolean remember) throws IOException {
        SessionStore candidate = new SessionStore(program, selected, create);
        try {
            adopt(selected, candidate, remember);
        } catch (IOException | RuntimeException | Error failure) {
            try {
                candidate.close();
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    /** Transfer an already owned and validated startup selection without a close/reopen interval. */
    void adopt(Path selected, SessionStore candidate, boolean remember) throws IOException {
        SessionEditor next = new SessionEditor(candidate.initialTabs(), candidate::save);
        attach(candidate, next, selected, remember);
        SessionStore previous = active;
        active = candidate;
        editor = next;
        path = selected;
        if (previous != null) {
            try {
                previous.close();
            } catch (IOException cleanup) {
                notifications.accept("Session switched. Previous handle cleanup failed. " + cleanup);
            }
        }
    }

    /** Keep the previous generation eligible through candidate validation and settings publication. */
    private void attach(SessionStore store, SessionEditor next, Path selected, boolean remember)
            throws IOException {
        boolean first = owner == null;
        if (first) {
            owner = new RecoveryOwner(program);
        }
        CaptureWorker candidate = null;
        try {
            recovery.register(owner.id(), next.revision().generation, selected, store.identity(),
                    store.contents(), next.tabs());
            candidate = new CaptureWorker(next, recovery, message -> notifications.accept(message));
            if (worker != null) {
                worker.discard(remember ? selected : null);
            } else if (remember) {
                recovery.materialize(selected);
            }
            worker = candidate;
        } catch (IOException | RuntimeException | Error failure) {
            try {
                if (candidate != null) {
                    candidate.discard(null);
                }
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            if (first) {
                try {
                    owner.close();
                } catch (IOException cleanup) {
                    failure.addSuppressed(cleanup);
                }
                owner = null;
            }
            throw failure;
        }
        try {
            recovery.materialize(null);
        } catch (IOException deferred) {
            notifications.accept("Startup path committed. INI update will retry on restart. " + deferred);
        }
    }

    /** Receives recovery diagnostics on the worker. Swing subscribers must dispatch to the EDT. */
    public void onNotification(Consumer<String> listener) {
        notifications = listener;
    }

    /** Check transfer of a startup store before releasing unused handles. */
    boolean owns(SessionStore store) {
        return active == store;
    }

    /** Returns the active editor after a successful transition. */
    public SessionEditor editor() {
        return editor;
    }

    /** Retrieve a committed-save maintenance warning after the worker has completed. */
    public String saveWarning() {
        return active.warning();
    }

    /** Returns the selected display path. */
    public Path path() {
        return path;
    }

    /** Release the active session after outstanding work completes. */
    @Override
    public void close() throws IOException {
        if (active != null) {
            worker.discard(null);
            active.close();
            owner.close();
            worker = null;
            owner = null;
            active = null;
            editor = null;
            path = null;
        }
    }
}
