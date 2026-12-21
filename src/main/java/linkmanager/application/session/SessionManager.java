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
    private volatile SessionEditor editor;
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

    /** Open on the lifecycle worker, holding the old store through conversion or validation. */
    boolean open(Path selected, SessionStartup.Prompts prompts) throws IOException {
        if (active.owns(selected)) {
            open(selected);
            return true;
        }
        SessionStore source = SessionStore.reserve(program, selected);
        try {
            linkmanager.storage.session.LegacySession legacy = source.inspect();
            if (legacy != null) {
                return SessionStartup.convert(program, prompts, this, source, selected, legacy);
            }
            adopt(selected, source, true);
            return true;
        } finally {
            if (source != active) {
                release(source);
            }
        }
    }

    /** Null XML creates a blank session. A committed destination already owns its new generation. */
    boolean create(Path selected, byte[] xml, SessionStartup.Prompts prompts) throws IOException {
        String generation = java.util.UUID.randomUUID().toString();
        SessionStore target = new linkmanager.storage.session.SessionDestination(program).switchTo(
                active, selected, xml, editor.revision().generation, generation,
                prompts::overwrite, prompts::replaceActive);
        if (target == null) {
            return false;
        }
        worker.stop();
        SessionEditor next = new SessionEditor(target.initialTabs(), target::save, generation);
        worker = capture(next);
        publish(selected, target, next);
        materialize();
        if (target.warning() != null) {
            notifications.accept(target.warning());
        }
        return true;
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
        publish(selected, candidate, next);
    }

    private void publish(Path selected, SessionStore candidate, SessionEditor next) {
        SessionStore previous = active;
        active = candidate;
        editor = next;
        path = selected;
        if (previous != null && previous != candidate) {
            release(previous);
        }
    }

    private void release(SessionStore store) {
        try {
            store.close();
        } catch (IOException cleanup) {
            notifications.accept("Session handle cleanup failed. " + cleanup);
        }
    }

    private CaptureWorker capture(SessionEditor next) {
        return new CaptureWorker(next, recovery, message -> {
            if (editor == next) {
                notifications.accept(message);
            }
        });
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
            candidate = capture(next);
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
        materialize();
    }

    private void materialize() {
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
            // Retirement committed. Attempt both releases even if the first close fails.
            try (RecoveryOwner lease = owner; SessionStore store = active) {
                worker = null;
                owner = null;
                active = null;
                editor = null;
                path = null;
            }
        }
    }
}
