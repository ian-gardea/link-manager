package linkmanager.application.session;

import java.io.IOException;
import java.nio.file.Path;
import linkmanager.application.port.OperationEvents;
import linkmanager.application.port.RecoveryService;
import linkmanager.application.port.SessionStorage.Session;
import linkmanager.application.port.SessionStorage;

/** Coordinates owned sessions on a serialized worker. Resolve pending-edit prompts before switching. */
public final class SessionManager implements AutoCloseable {
    private final SessionStorage storage;
    private Session active;
    private volatile SessionEditor editor;
    private Path path;
    private final RecoveryService recovery;
    private RecoveryService.Owner owner;
    private RecoveryCaptureWorker worker;
    private volatile OperationEvents notifications = System.err::println;

    /** Use instance-scoped storage and recovery services on the serialized lifecycle worker. */
    public SessionManager(SessionStorage storage, RecoveryService recovery) {
        this.storage = storage;
        this.recovery = recovery;
    }

    /** Keep the selected alias with this editor, even when a previous handle is reused. */
    private static SessionEditor.SaveAction saveAt(Session session, Path selected) {
        return (tabs, generation, revision) -> session.save(tabs, generation, revision, selected);
    }

    /** Open an existing alternative and remember it only after ownership and validation succeed. */
    public void open(Path selected) throws IOException {
        if (!selected.isAbsolute()) {
            throw new IOException("Select an absolute session path: " + selected);
        }
        if (active != null && active.owns(selected)) {
            SessionEditor reopened = new SessionEditor(active.reload(), saveAt(active, selected));
            attach(active, reopened, selected, true);
            editor = reopened;
            path = selected;
            return;
        }
        activate(selected);
    }

    /** Open on the lifecycle worker, holding the old store through conversion or validation. */
    boolean open(Path selected, SessionStartup.Prompts prompts) throws IOException {
        if (active.owns(selected)) {
            open(selected);
            return true;
        }
        Session source = storage.reserve(selected);
        try {
            SessionStorage.Legacy legacy = source.inspect();
            if (legacy != null) {
                return SessionStartup.convert(storage, recovery, prompts, this, source, selected, legacy);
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
        Session target = storage.switchTo(
                active, selected, xml, editor.revision().generation, generation,
                prompts::overwrite, prompts::replaceActive);
        if (target == null) {
            return false;
        }
        worker.stop();
        SessionEditor next = new SessionEditor(target.initialTabs(), saveAt(target, selected), generation);
        worker = capture(next);
        publish(selected, target, next);
        materialize();
        if (target.warning() != null) {
            notifications.publish(target.warning());
        }
        return true;
    }

    /** Keep the former owner and edits intact until candidate preparation succeeds. */
    private void activate(Path selected) throws IOException {
        Session candidate = storage.open(selected, false);
        try {
            adopt(selected, candidate, true);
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
    void adopt(Path selected, Session candidate, boolean remember) throws IOException {
        SessionEditor next = new SessionEditor(candidate.initialTabs(), saveAt(candidate, selected));
        attach(candidate, next, selected, remember);
        publish(selected, candidate, next);
    }

    /** Install the new session before releasing the old handle. An alias may reuse that handle. */
    private void publish(Path selected, Session candidate, SessionEditor next) {
        Session previous = active;
        active = candidate;
        editor = next;
        path = selected;
        if (previous != null && previous != candidate) {
            release(previous);
        }
    }

    /** Report cleanup failures separately because the active session has already changed. */
    private void release(Session store) {
        try {
            store.close();
        } catch (IOException cleanup) {
            notifications.publish("Session handle cleanup failed. " + cleanup);
        }
    }

    /** Forward recovery messages only while the associated editor is current. */
    private RecoveryCaptureWorker capture(SessionEditor next) {
        return new RecoveryCaptureWorker(next, recovery, message -> {
            if (editor == next) {
                notifications.publish(message);
            }
        });
    }

    /** Keep the previous generation eligible through candidate validation and settings publication. */
    private void attach(Session store, SessionEditor next, Path selected, boolean remember)
            throws IOException {
        boolean first = owner == null;
        if (first) {
            owner = recovery.acquire();
        }
        RecoveryCaptureWorker candidate = null;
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

    /** Replay the durable path decision so startup can still find the selected session. */
    private void materialize() {
        try {
            recovery.materialize(null);
        } catch (IOException deferred) {
            notifications.publish("Startup path committed. INI update will retry on restart. " + deferred);
        }
    }

    /** Receives recovery diagnostics on the worker. Swing subscribers must dispatch to the EDT. */
    public void onNotification(OperationEvents listener) {
        notifications = listener;
    }

    /** Check transfer of a startup store before releasing unused handles. */
    boolean owns(Session store) {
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
            try (RecoveryService.Owner lease = owner; Session store = active) {
                worker = null;
                owner = null;
                active = null;
                editor = null;
                path = null;
            }
        }
    }
}
