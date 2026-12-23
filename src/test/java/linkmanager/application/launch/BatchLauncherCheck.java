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
        return new ConsoleBatch() {
            public CompletionStage<Integer> submit(String name, CommandTarget command) {
                calls.add(command.value);
                return result;
            }
            public void close() { calls.add("end"); }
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

    /** Run mixed batches with assertions enabled and no external processes. */
    public static void main(String[] args) throws Exception {
        try (BatchLauncherCheck check = new BatchLauncherCheck()) {
            check.exercise();
        }
        System.out.println("Batch launcher passed");
    }
}
