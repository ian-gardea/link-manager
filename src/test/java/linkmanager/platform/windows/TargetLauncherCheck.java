package linkmanager.platform.windows;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;
import linkmanager.model.target.*;
import linkmanager.application.launch.WindowsCommandLine;

/** Disposable native probes. The child records its actual working directory and argv. */
public final class TargetLauncherCheck {
    interface Kernel extends com.sun.jna.win32.StdCallLibrary {
        com.sun.jna.WString GetCommandLineW();
    }

    /** Run as the argument recorder when invoked by the test, otherwise coordinate native launch trials. */
    public static void main(String[] args) throws Exception {
        if (args.length > 0) {
            String line = com.sun.jna.Native.load("kernel32", Kernel.class).GetCommandLineW().toString();
            Files.write(Paths.get("result.txt"), Arrays.asList(args));
            Files.write(Paths.get("native.txt"), Collections.singletonList(line));
            return;
        }
        Path work = Files.createTempDirectory("launch ☃ ");
        try (WindowsTargetLauncher platform = new WindowsTargetLauncher()) {
            List<String> values = Arrays.asList("two words", "", "a\"b", "café", "trail\\", "\\\"q", "&%X%");
            List<String> line = new ArrayList<>(Arrays.asList("-cp",
                    Paths.get(TargetLauncherCheck.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString(),
                    TargetLauncherCheck.class.getName()));
            line.addAll(values);
            line.add("雪");
            line.set(1, line.get(1) + File.pathSeparator + new File(LinkTarget.class
                    .getProtectionDomain().getCodeSource().getLocation().toURI())
                    + File.pathSeparator + new File(com.sun.jna.Native.class
                    .getProtectionDomain().getCodeSource().getLocation().toURI()));
            String exe = System.getProperty("java.home") + "\\bin\\java.exe";
            ApplicationTarget parsed = WindowsCommandLine.parse(WindowsCommandLine.format(exe, line), work.toString());
            assert parsed.equals(new ApplicationTarget(exe, line, work.toString()));
            platform.dispatch(parsed).get().toCompletableFuture().get(10, TimeUnit.SECONDS);
            assert Files.readAllLines(work.resolve("native.txt")).get(0).contains("雪");
            assert Files.readAllLines(work.resolve("result.txt")).subList(0, values.size()).equals(values);
            System.out.println("Application passed");
            platform.dispatch(new PathTarget("%SystemRoot%\\System32\\where.exe")).get()
                    .toCompletableFuture().get(10, TimeUnit.SECONDS);
            System.out.println("Shell executable passed");
            Files.delete(work.resolve("native.txt"));
            Files.delete(work.resolve("result.txt"));
            Path shortcut = work.resolve("test ☃.lnk");
            ProcessBuilder create = new ProcessBuilder(System.getenv("SystemRoot")
                    + "\\System32\\WindowsPowerShell\\v1.0\\powershell.exe", "-NoProfile", "-NonInteractive",
                    "-Command", "$s=(New-Object -ComObject WScript.Shell).CreateShortcut($env:LM_SHORTCUT);"
                    + "$s.TargetPath=$env:LM_EXE;$s.WorkingDirectory=$env:LM_WORK;$s.Arguments=$env:LM_ARGS;$s.Save()");
            Path staging = Files.createTempDirectory("shortcut").resolve("test.lnk");
            create.environment().put("LM_SHORTCUT", staging.toString());
            create.environment().put("LM_EXE", System.getProperty("java.home") + "\\bin\\javaw.exe");
            create.environment().put("LM_WORK", staging.getParent().toString());
            create.environment().put("LM_ARGS", "-cp " + WindowsCommandLine.quote(line.get(1))
                    + " " + TargetLauncherCheck.class.getName() + " shortcut");
            Process setup = create.inheritIO().start();
            if (!setup.waitFor(180, TimeUnit.SECONDS)) {
                setup.destroyForcibly();
                throw new AssertionError("Shortcut setup timed out");
            }
            if (setup.exitValue() != 0) throw new AssertionError("Shortcut setup failed");
            Files.move(staging, shortcut);
            assert !platform.dispatch(new PathTarget(shortcut.toString())).isPresent();
            Path directory = staging.getParent();
            for (int trial = 0; trial < 100 && !Files.exists(directory.resolve("native.txt")); trial++) Thread.sleep(100);
            assert Files.readAllLines(directory.resolve("result.txt")).equals(Collections.singletonList("shortcut"));
            Files.delete(directory.resolve("result.txt"));
            Files.delete(directory.resolve("native.txt"));
            // The shortcut has no waitable handle. Its child may still hold the working directory.
            for (int retry = 0; ; retry++) {
                try {
                    Files.delete(directory);
                    break;
                } catch (FileSystemException busy) {
                    if (retry >= 100) throw busy;
                    Thread.sleep(50);
                }
            }
            Files.delete(shortcut);
            System.out.println("Shell shortcut passed");
            try {
                platform.dispatch(new PathTarget(work.resolve("absent.txt").toString()));
                throw new AssertionError();
            } catch (IOException expected) {
                System.out.println(expected.getMessage());
            }
        }
        ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r);
            thread.setDaemon(true);
            return thread;
        });
        try (WindowsConsoleBatch batch = new WindowsConsoleBatch(worker, false)) {
            CompletionStage<Integer> first = batch.submit("First", new CommandTarget("set LM_PROBE=yes & exit 7"));
            CompletionStage<Integer> next = batch.submit("Second", new CommandTarget("if defined LM_PROBE exit 9"));
            CompletionStage<Integer> last = batch.submit("Third", new CommandTarget("echo hello | find \"hello\""));
            for (CompletionStage<Integer> status : Arrays.asList(first, next, last)) {
                System.out.println(status.toCompletableFuture().get(12, TimeUnit.SECONDS));
            }
            assert first.toCompletableFuture().join() == 7;
            assert next.toCompletableFuture().join() == 0;
            assert last.toCompletableFuture().join() == 0;
        }
        try (WindowsConsoleBatch batch = new WindowsConsoleBatch(worker, false)) {
            CompletionStage<Integer> ready = batch.submit("Ready", new CommandTarget("exit 0"));
            assert ready.toCompletableFuture().get(10, TimeUnit.SECONDS) == 0;
            CompletionStage<Integer> waiting = batch.submit("Input", new CommandTarget("pause"));
            CompletionStage<Integer> queued = batch.submit("Queued", new CommandTarget("exit 0"));
            batch.disconnect();
            for (CompletionStage<Integer> interrupted : Arrays.asList(waiting, queued)) {
                try {
                    interrupted.toCompletableFuture().get(5, TimeUnit.SECONDS);
                    throw new AssertionError("Expected console closure");
                } catch (ExecutionException expected) {
                    assert expected.getCause() instanceof IOException;
                }
            }
            System.out.println("Console closure passed");
        } finally {
            worker.shutdown();
            Files.deleteIfExists(work.resolve("result.txt"));
            Files.deleteIfExists(work.resolve("native.txt"));
            Files.delete(work);
        }
    }
}
