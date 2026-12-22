package linkmanager.application.launch;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import linkmanager.application.port.*;
import linkmanager.model.Link;
import linkmanager.model.target.*;

/** Serial dispatch with concurrent completion. Call run, activate and close on the UI thread. */
public final class BatchLauncher implements AutoCloseable {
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
        this.platform = platform;
        this.events = events;
        this.post = post;
    }

    /** Retire pending dispatch slots and suppress callbacks from previous sessions. */
    public void activate(String generation) {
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
        events.publish("Running " + links.size() + " selected link" + (links.size() == 1 ? "." : "s."));
        try {
            worker.execute(() -> dispatch(session, links, skips));
        } catch (RejectedExecutionException full) {
            events.publish("Launch queue full. Skipped all " + links.size() + " links.");
        }
    }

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
                String prefix = "[" + (i + 1) + "/" + links.size() + "] ";
                Attempt token = new Attempt();
                String skip = skips.get(link.entryKey);
                if (skip == null) {
                    Attempt prior = session.active.putIfAbsent(link.entryKey, token);
                    if (prior != null) skip = prior.state;
                }
                if (skip != null) {
                    report(session, prefix + "Link " + link.name + " is already " + skip + ". Skipped.");
                    continue;
                }
                boolean command = link.target instanceof CommandTarget;
                boolean app = link.target instanceof ApplicationTarget;
                String label = (command ? "Command " : app ? "Application " : "Link ") + link.name;
                try {
                    CompletionStage<?> completion;
                    if (command) {
                        if (console == null) console = platform.console();
                        completion = console.submit(link.name, (CommandTarget) link.target);
                    } else {
                        completion = platform.dispatch(link.target).orElse(null);
                    }
                    accepted++;
                    token.state = "running";
                    report(session, prefix + label + (command ? " submitted." : app ? " started."
                            : link.target instanceof WebTarget ? " sent to the default browser." : " dispatched."));
                    if (completion == null) {
                        session.active.remove(link.entryKey, token);
                    } else {
                        completion.whenComplete((code, error) -> {
                            if (!session.active.remove(link.entryKey, token)) return;
                            String result = error != null ? (command ? " interrupted. Command console closed or unavailable."
                                    : " status unavailable.") : " has exited.";
                            if (command && error == null) {
                                result = (Integer.valueOf(0).equals(code) ? " completed" : " failed")
                                        + " with exit code " + code + ".";
                            }
                            report(session, label + result);
                        });
                    }
                } catch (IOException | RuntimeException | LinkageError failure) {
                    session.active.remove(link.entryKey, token);
                    failed++;
                    report(session, prefix + label + " failed. " + (failure instanceof IOException
                            ? failure.getMessage() : "Invalid target or unavailable launch service."));
                }
            }
        } finally {
            if (console != null) console.close();
        }
        report(session, "Batch dispatch complete. " + accepted + " accepted, " + failed + " failed, "
                + (links.size() - accepted - failed) + " skipped.");
    }

    /** Abandon undispatched work without terminating launched applications. */
    @Override public void close() {
        current = null;
        worker.shutdownNow();
        platform.close();
    }
}
