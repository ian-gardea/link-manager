package linkmanager.application.launch;

import java.io.IOException;
import static linkmanager.application.port.LogSettings.Level.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import linkmanager.application.port.*;
import linkmanager.application.session.SessionValidator;
import linkmanager.model.Link;
import linkmanager.model.target.*;

/** Serial dispatch with concurrent completion. Call run, activate and close on the UI thread. */
public final class BatchLauncher implements AutoCloseable {
    private final Diagnostics log;
    private final TargetLauncher platform;
    private final OperationEvents events;
    private final Consumer<Runnable> post;
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(32), task -> {
                Thread thread = new Thread(task, "Link dispatch");
                thread.setDaemon(true);
                return thread;
            });
    private volatile Session current;

    private static final class Session {
        final String generation;
        final ConcurrentMap<String, Attempt> active = new ConcurrentHashMap<>();
        Session(String generation) { this.generation = generation; }
    }

    private static final class Attempt {
        volatile String state = "launching";
    }

    /** Bind a worker adapter and UI scheduler. Initial progress is delivered synchronously. */
    public BatchLauncher(TargetLauncher platform, OperationEvents events, Consumer<Runnable> post) {
        this(platform, events, post, Diagnostics.NONE);
    }

    public BatchLauncher(TargetLauncher platform, OperationEvents events, Consumer<Runnable> post, Diagnostics log) {
        this.log = log;
        this.platform = platform;
        this.events = events;
        this.post = post;
    }

    /** Retire pending dispatch slots and suppress callbacks from previous sessions. */
    public synchronized void activate(String generation) {
        if (current == null || !current.generation.equals(generation)) {
            current = new Session(generation);
            worker.getQueue().clear();
        }
    }

    /** Freeze immutable entries and invocation-time exclusions before joining the FIFO. */
    public void run(List<Link> selection) {
        if (selection.isEmpty()) return;
        Session session = current;
        List<Link> links = new ArrayList<>(selection);
        Map<String, String> skips = new HashMap<>();
        for (Link link : links) {
            Attempt prior = session.active.get(link.entryKey);
            if (prior != null) skips.put(link.entryKey, prior.state);
        }
        log.log(INFO, "Launcher", "Selected count=" + links.size());
        events.publish("Running " + links.size() + " selected link" + (links.size() == 1 ? "." : "s."));
        try {
            worker.execute(() -> dispatch(session, links, skips));
        } catch (RejectedExecutionException full) {
            log.log(WARN, "Launcher", "Queue full");
            events.publish("Launch queue full. Skipped all " + links.size() + " links.");
        }
    }

    /** Marshal a message to the UI and suppress it if its session was replaced in transit. */
    private void report(Session session, String message) {
        post.accept(() -> {
            if (session == current) events.publish(message);
        });
    }

    /** Submit commands lazily so intervening non-console launches never wait for command exit. */
    private void dispatch(Session session, List<Link> links, Map<String, String> skips) {
        int accepted = 0, failed = 0;
        ConsoleBatch console = null;
        try {
            for (int i = 0; i < links.size() && current == session; i++) {
                Link link = links.get(i);
                long start = System.nanoTime();
                // IDs in imported XML can be arbitrary text. Only emit standard UUIDs.
                String identifier = link.id != null && link.id.matches("(?i)[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}")
                        ? " linkId=" + link.id : "";
                String id = "generation=" + session.generation + identifier + " index=" + (i + 1)
                        + " type=" + link.target.getClass().getSimpleName();
                String prefix = "[" + (i + 1) + "/" + links.size() + "] ";
                Attempt token = new Attempt();
                String skip = skips.get(link.entryKey);
                // Check again at dispatch time because an earlier queued batch may now own this entry.
                if (skip == null) {
                    Attempt prior = session.active.putIfAbsent(link.entryKey, token);
                    if (prior != null) skip = prior.state;
                }
                if (skip != null) {
                    log.log(WARN, "Launcher", "Skipped active link " + id);
                    report(session, prefix + "Link " + link.name + " is already " + skip + ". Skipped.");
                    continue;
                }
                boolean command = link.target instanceof CommandTarget;
                boolean app = link.target instanceof ApplicationTarget;
                String label = (command ? "Command " : app ? "Application " : "Link ") + link.name;
                try {
                    CompletionStage<?> completion;
                    if (command) {
                        // Open a console only for a command that survived both exclusion checks.
                        if (console == null) console = platform.console();
                        // Only the in-memory queue insertion shares the retirement gate with Swing.
                        synchronized (this) {
                            if (current != session) break;
                            completion = console.submit(link.name, (CommandTarget) link.target);
                        }
                    } else {
                        if (link.target instanceof WebTarget) SessionValidator.validateTarget(link.target);
                        if (current != session) break;
                        completion = platform.dispatch(link.target).orElse(null);
                    }
                    accepted++;
                    log.log(DEBUG, "Launcher", "Dispatched " + id + " durationUs=" + (System.nanoTime() - start) / 1000);
                    token.state = "running";
                    report(session, prefix + label + (command ? " submitted." : app ? " started."
                            : link.target instanceof WebTarget ? " sent to the default browser." : " dispatched."));
                    if (completion == null) {
                        session.active.remove(link.entryKey, token);
                    } else {
                        completion.whenComplete((code, error) -> {
                            // Only this launch can free its slot. A late completion must leave a newer launch alone.
                            if (!session.active.remove(link.entryKey, token)) return;
                            String result = error != null ? (command ? " interrupted. Command console closed or unavailable."
                                    : " status unavailable.") : " has exited.";
                            if (command && error == null) {
                                result = (Integer.valueOf(0).equals(code) ? " completed" : " failed")
                                        + " with exit code " + code + ".";
                            }
                            if (error != null || (command && !Integer.valueOf(0).equals(code))) {
                                log.log(ERROR, "Launcher", "Completion failed " + id
                                        + (code instanceof Integer ? " exit=" + code : ""), error);
                            }
                            report(session, label + result);
                        });
                    }
                } catch (IOException | RuntimeException | LinkageError failure) {
                    session.active.remove(link.entryKey, token);
                    failed++;
                    String nativeCode = failure instanceof TargetLauncher.NativeFailure
                            ? " windowsError=" + ((TargetLauncher.NativeFailure) failure).code : "";
                    log.log(ERROR, "Launcher", "Dispatch failed " + id + nativeCode, failure);
                    report(session, prefix + label + " failed. " + (failure instanceof IOException
                            ? failure.getMessage() : "Invalid target or unavailable launch service."));
                }
            }
        } finally {
            if (console != null) console.close();
        }
        log.log(INFO, "Launcher", "Accepted=" + accepted + " failed=" + failed
                + " skipped=" + (links.size() - accepted - failed));
        report(session, "Batch dispatch complete. " + accepted + " accepted, " + failed + " failed, "
                + (links.size() - accepted - failed) + " skipped.");
    }

    /** Abandon undispatched work without terminating launched applications. */
    @Override public void close() {
        synchronized (this) {
            current = null;
        }
        worker.shutdownNow();
        platform.close();
    }
}
