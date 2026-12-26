package linkmanager.application.launch;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import linkmanager.application.port.*;
import linkmanager.model.*;
import linkmanager.model.target.*;

/** Controlled mixed dispatch and completion. No target leaves the fake adapter. */
public final class BatchLauncherCheck implements TargetLauncher {
    private final List<String> calls = new CopyOnWriteArrayList<>();
    private final BlockingQueue<String> events = new LinkedBlockingQueue<>();
    private final CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
    private CompletableFuture<Void> exit = new CompletableFuture<>();
    private CompletableFuture<Integer> result = new CompletableFuture<>();
    private CountDownLatch creating, resume, closed;

    @Override public Optional<CompletionStage<Void>> dispatch(LinkTarget target) throws IOException {
        calls.add(target.value);
        if ("missing".equals(target.value)) throw new IOException("File not found.");
        if ("slow".equals(target.value)) {
            entered.countDown();
            try {
                release.await();
            } catch (InterruptedException stop) {
                throw new IOException();
            }
        }
        return target instanceof ApplicationTarget ? Optional.of(exit) : Optional.empty();
    }

    @Override public ConsoleBatch console() {
        calls.add("console");
        if (creating != null) {
            creating.countDown();
            try {
                if (!resume.await(5, TimeUnit.SECONDS)) throw new AssertionError("Blocked activation");
            } catch (InterruptedException ignored) {
                // Model a platform call which still returns a channel after shutdown.
            }
        }
        return new ConsoleBatch() {
            public CompletionStage<Integer> submit(String name, CommandTarget command) {
                calls.add(command.value);
                return result;
            }
            public void close() {
                calls.add("end");
                if (closed != null) closed.countDown();
            }
        };
    }

    /** Wait for a matching status fragment from asynchronous dispatch. */
    private void expect(String part) throws Exception {
        String message;
        while ((message = events.poll(3, TimeUnit.SECONDS)) != null) {
            assert !message.contains("secret");
            if (message.contains(part)) return;
        }
        throw new AssertionError(part + " " + calls);
    }

    /** Control completion order explicitly to test exclusions, failures and session changes. */
    private void exercise() throws Exception {
        Link a = new Link("", "Alpha", new ApplicationTarget("app", Collections.emptyList(), null));
        Link b = new Link("", "Beta", a.target);
        Link c = new Link("c", "Charlie", new CommandTarget("secret"));
        Link d = new Link("d", "Delta", new PathTarget("missing"));
        Link e = new Link("e", "Echo", new WebTarget("https://example.invalid/?secret"));
        Link f = new Link("f", "Foxtrot", new CommandTarget("next"));
        Link slow = new Link("s", "Slow", new PathTarget("slow"));
        try (BatchLauncher launcher = new BatchLauncher(this, events::add, Runnable::run)) {
            launcher.activate("one");
            launcher.run(Arrays.asList(new Link("bad", "Invalid", new WebTarget("file:///sample.txt")),
                    new Link("good", "Good", new WebTarget("example.com"))));
            expect("1 accepted, 1 failed");
            assert calls.equals(Collections.singletonList("example.com"));
            calls.clear();
            List<Link> links = new ArrayList<>(Arrays.asList(d,c,e,a,f,b));
            launcher.run(links);
            links.clear();
            expect("File not found.");
            expect("5 accepted, 1 failed, 0 skipped");
            assert calls.equals(Arrays.asList("missing","console","secret",e.target.value,"app","next","app","end"));
            launcher.run(Arrays.asList(a.revised("Changed", a.target), c, e));
            expect("1 accepted, 0 failed, 2 skipped");
            result.complete(7);
            expect("failed with exit code 7");
            exit.complete(null);
            expect("has exited");
            exit = new CompletableFuture<>();
            launcher.run(Arrays.asList(a));
            expect("1 accepted, 0 failed, 0 skipped");
            exit.completeExceptionally(new IOException());
            expect("status unavailable");
            launcher.run(Arrays.asList(a));
            expect("1 accepted, 0 failed, 0 skipped");

            Section section = new Section("sec","Order",Arrays.asList(e,d));
            for (String sort : Arrays.asList("CUSTOM","NAME","TYPE")) {
                calls.clear();
                Tab tab = new Tab("t", "Tab", false, sort, Collections.singletonList(section));
                launcher.run(LinkProjection.visibleLinks(tab, section));
                expect("1 accepted, 1 failed");
                assert calls.get(0).equals(sort.equals("CUSTOM") ? e.target.value : d.target.value);
            }
            calls.clear();
            exit = new CompletableFuture<>();
            launcher.run(Arrays.asList(a,slow,d));
            assert entered.await(3, TimeUnit.SECONDS);
            launcher.run(Arrays.asList(slow));
            launcher.activate("two");
            CompletableFuture<Void> stale = exit;
            exit = new CompletableFuture<>();
            launcher.run(Arrays.asList(a));
            release.countDown();
            expect("1 accepted, 0 failed, 0 skipped");
            stale.complete(null);
            launcher.run(Arrays.asList(a));
            expect("0 accepted, 0 failed, 1 skipped");
            assert calls.equals(Arrays.asList("app","slow","app"));
        }
    }

    /** Hold one dispatch while filling all 32 waiting slots. No sleeps or native launches. */
    private void saturation() throws Exception {
        Link slow = new Link("s", "Slow", new PathTarget("slow"));
        try (BatchLauncher launcher = new BatchLauncher(this, events::add, Runnable::run)) {
            launcher.activate("queue");
            launcher.run(Collections.singletonList(slow));
            assert entered.await(3, TimeUnit.SECONDS);
            List<String> expected = new ArrayList<>();
            expected.add("slow");
            // This entry must stay excluded even after the original dispatch finishes.
            launcher.run(Collections.singletonList(slow));
            for (int i = 1; i < 32; i++) {
                String name = "queued-" + i;
                launcher.run(Collections.singletonList(new Link(name, name, new PathTarget(name))));
                expected.add(name);
            }
            Link rejected = new Link("overflow", "Overflow", new PathTarget("overflow"));
            launcher.run(Arrays.asList(rejected, slow));
            expect("Launch queue full. Skipped all 2 links.");
            release.countDown();
            expect("0 accepted, 0 failed, 1 skipped");
            for (int i = 1; i < 32; i++) expect("1 accepted, 0 failed, 0 skipped");
            assert calls.equals(expected) : calls;
            launcher.run(Collections.singletonList(rejected));
            expect("1 accepted, 0 failed, 0 skipped");
            expected.add("overflow");
            assert calls.equals(expected) : calls;
        } finally {
            release.countDown();
        }
    }

    private void duringCreation(String generation) throws Exception {
        creating = new CountDownLatch(1);
        resume = new CountDownLatch(1);
        closed = new CountDownLatch(1);
        BatchLauncher launcher = new BatchLauncher(this, events::add, Runnable::run);
        try {
            launcher.activate("original");
            launcher.run(Collections.singletonList(new Link("c", "Test", new CommandTarget("command"))));
            assert creating.await(3, TimeUnit.SECONDS);
            if (generation == null) launcher.close();
            else launcher.activate(generation);
            resume.countDown();
            assert closed.await(3, TimeUnit.SECONDS);
            assert calls.equals("original".equals(generation) ? Arrays.asList("console", "command", "end")
                    : Arrays.asList("console", "end")) : calls;
        } finally {
            resume.countDown();
            launcher.close();
        }
    }

    /** Run mixed batches with assertions enabled and no external processes. */
    public static void main(String[] args) throws Exception {
        try (BatchLauncherCheck check = new BatchLauncherCheck()) {
            check.saturation();
        }
        for (String generation : new String[]{"new", "open", null, "original"}) {
            try (BatchLauncherCheck check = new BatchLauncherCheck()) {
                check.duringCreation(generation);
            }
        }
        try (BatchLauncherCheck check = new BatchLauncherCheck()) {
            check.exercise();
        }
        System.out.println("Batch launcher passed");
    }
}
