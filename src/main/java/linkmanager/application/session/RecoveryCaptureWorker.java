package linkmanager.application.session;

import java.io.IOException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import linkmanager.application.port.OperationEvents;
import linkmanager.application.port.RecoveryService;

/**
 * One pending sample and one in-flight stage per generation. Only queue operations take
 * this monitor. The EDT never serializes XML, waits on SQLite or joins a worker.
 */
final class RecoveryCaptureWorker {
    private static final long INTERVAL = TimeUnit.SECONDS.toNanos(2);
    private final ScheduledThreadPoolExecutor worker = new ScheduledThreadPoolExecutor(1, task -> {
        Thread thread = new Thread(task, "session-recovery");
        thread.setDaemon(true);
        return thread;
    });
    private final RecoveryService store;
    private final String generation;
    private final OperationEvents notify;
    private SessionEditor.Revision latest;
    private long oldest;
    private long cleanThrough;
    private ScheduledFuture<?> scheduled;
    private boolean stopped;

    RecoveryCaptureWorker(SessionEditor editor, RecoveryService store, OperationEvents notify) {
        this.store = store;
        this.notify = notify;
        generation = editor.revision().generation;
        worker.setRemoveOnCancelPolicy(true);
        editor.onRevision(revision -> request(revision, !editor.hasPendingChanges()));
    }

    /** More edits replace the sample without moving its deadline. Clean revisions get priority. */
    private synchronized void request(SessionEditor.Revision revision, boolean clean) {
        if (stopped || (latest != null && latest.number > revision.number)) {
            return;
        }
        if (latest == null) {
            oldest = System.nanoTime();
        }
        latest = revision;
        if (clean) {
            cleanThrough = Math.max(cleanThrough, revision.number);
            if (scheduled != null && scheduled.cancel(false)) {
                scheduled = null;
            }
        }
        if (scheduled == null) {
            schedule(clean ? 0 : INTERVAL);
        }
    }

    /** Queue a single capture after a delay in nanoseconds. The caller holds the worker monitor. */
    private void schedule(long delay) {
        scheduled = worker.schedule(this::capture, delay, TimeUnit.NANOSECONDS);
    }

    /** Publish the newest queued revision on the worker thread and retry transient failures. */
    private void capture() {
        SessionEditor.Revision sample;
        long start;
        synchronized (this) {
            scheduled = null;
            if (stopped || latest == null) {
                return;
            }
            // Detach the sample so a concurrent edit can start its own deadline during serialization.
            sample = latest;
            latest = null;
            start = oldest;
        }
        long sampled = System.nanoTime();
        try {
            // Build the XML outside the monitor so typing does not wait for serialization.
            byte[] image = store.stage(sample.tabs);
            synchronized (this) {
                // A save or undo may have made this older sample obsolete while it was being encoded.
                if (stopped || sample.number < cleanThrough) {
                    return;
                }
            }
            store.publish(generation, sample.number, image);
            long end = System.nanoTime();
            if (end - start > TimeUnit.SECONDS.toNanos(10) || end - sampled > TimeUnit.SECONDS.toNanos(6)) {
                notify.publish("Recovery for revision " + sample.number + " took "
                        + TimeUnit.NANOSECONDS.toMillis(end - start) + " ms.");
            }
        } catch (IOException | RuntimeException failure) {
            synchronized (this) {
                if (stopped) {
                    return;
                }
                // Prefer any newer edit but keep the original deadline for reporting slow recovery.
                if (latest == null) {
                    latest = sample;
                }
                oldest = start;
                if (scheduled == null) {
                    schedule(TimeUnit.SECONDS.toNanos(1));
                }
            }
            notify.publish("Recovery failed for revision " + sample.number + ". Retrying. " + failure);
        }
    }

    /** Retire durably before stopping. A failed discard leaves the current worker usable. */
    void discard(java.nio.file.Path next) throws IOException {
        store.discard(generation, next);
        stop();
    }

    /** A destination commit can perform the durable discard itself. */
    void stop() {
        synchronized (this) {
            stopped = true;
            latest = null;
            if (scheduled != null) {
                scheduled.cancel(false);
            }
        }
        worker.shutdown();
    }
}
