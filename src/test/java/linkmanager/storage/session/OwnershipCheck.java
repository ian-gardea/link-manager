package linkmanager.storage.session;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import linkmanager.SessionServices;
import linkmanager.application.session.SessionEditor;
import linkmanager.application.session.SessionManager;
import linkmanager.application.session.SessionStartup;
import linkmanager.platform.windows.SessionFileLock;
import linkmanager.storage.settings.StartupSettings;
import linkmanager.storage.xml.DefaultSessionFactory;

/** Windows two-process regression harness. Uses only disposable fixtures. Run with -ea. */
public final class OwnershipCheck {
    private interface Attempt {
        void run() throws IOException;
    }

    /** Require a conflicting access attempt to fail instead of silently sharing the file. */
    private static void denied(Attempt attempt) throws IOException {
        try {
            attempt.run();
            throw new AssertionError("Competing operation succeeded");
        } catch (IOException expected) {
            // Positive controls exercise these paths outside the ownership interval.
        }
    }

    /** Exercise actual filesystem operations independently of the application adapter. */
    private static void compete(Path file, Path replacement) throws IOException {
        denied(() -> Files.readAllBytes(file));
        denied(() -> FileChannel.open(file, StandardOpenOption.WRITE).close());
        denied(() -> {
            try (FileChannel channel = FileChannel.open(file)) {
                channel.map(FileChannel.MapMode.READ_ONLY, 0, 1);
            }
        });
        denied(() -> Files.delete(file));
        denied(() -> Files.move(file, file.resolveSibling("renamed.xml")));
        denied(() -> Files.move(replacement, file, StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING));
    }

    /** Pause a separate JVM at a known ownership or write boundary. */
    private static void child(Path program, Path file, String mode) throws Exception {
        if ("normal".equals(mode)) {
            try (SessionManager manager = SessionServices.manager(program)) {
                manager.open(file);
                pause();
                manager.editor().commands(0).renameTab("Saved");
                manager.editor().save();
                pause();
            }
        } else {
            try (SessionFileLock lock = new SessionFileLock(file, false)) {
                byte[] old = lock.read();
                byte[] next = DefaultSessionFactory.contents();
                LegacyRollbackFixture.prepare(program, lock, old, next);
                pause();
                if ("partial".equals(mode)) {
                    System.arraycopy(next, 0, old, 0, 60);
                    lock.writeVerified(old);
                } else {
                    lock.writeVerified(next);
                }
                pause();
            }
        }
    }

    /** Keep the child alive while the parent probes ownership. */
    private static void pause() throws IOException {
        System.out.println("ready");
        System.out.flush();
        System.in.read();
    }

    /** Compare access through the original name, an alias and an unrelated file across JVMs. */
    private static void processes(Path program, Path file, Path alias, Path other) throws Exception {
        for (String mode : new String[]{"normal", "partial", "complete"}) {
            System.out.println(mode);
            byte[] original = Files.readAllBytes(file);
            Process owner = new ProcessBuilder(Paths.get(System.getProperty("java.home"), "bin", "java.exe")
                    .toString(), "-ea", "-cp", System.getProperty("java.class.path"),
                    OwnershipCheck.class.getName(), program.toString(), file.toString(), mode)
                    .redirectError(ProcessBuilder.Redirect.INHERIT).start();
            try (BufferedReader status = new BufferedReader(new InputStreamReader(owner.getInputStream()))) {
                assert "ready".equals(status.readLine());
                compete(file, other);
                denied(() -> Files.readAllBytes(alias));
                denied(() -> FileChannel.open(alias, StandardOpenOption.WRITE).close());
                denied(() -> new SessionStore(program, alias, false).close());
                denied(() -> new SessionStore(program, file.resolveSibling("CUSTOM.XML"), false).close());
                try (SessionStore independent = new SessionStore(program, other, false)) {
                    assert independent.initialTabs().size() == 1;
                }
                // NTFS can unlink an unused additional name. The active name and data must survive.
                Path extra = file.resolveSibling("extra.xml");
                if (Files.exists(extra)) {
                    try {
                        Files.delete(extra);
                    } catch (IOException protectedName) {
                        assert Files.exists(extra);
                    }
                    assert Files.isSameFile(file, alias);
                    compete(file, other);
                }
                owner.getOutputStream().write(1);
                owner.getOutputStream().flush();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
                do {
                    compete(file, other);
                    if (System.nanoTime() > deadline) {
                        throw new AssertionError("Timed out waiting for owner");
                    }
                } while (!status.ready() && owner.isAlive());
                assert "ready".equals(status.readLine());
                compete(file, other);
                if ("normal".equals(mode)) {
                    owner.getOutputStream().close();
                    assert owner.waitFor(15, TimeUnit.SECONDS) && owner.exitValue() == 0;
                }
            } finally {
                owner.destroyForcibly();
                if (!owner.waitFor(15, TimeUnit.SECONDS)) {
                    throw new AssertionError("Owner did not terminate");
                }
            }
            // Windows can finish tearing down file objects after the process becomes signaled.
            for (int retry = 0; retry < 100; retry++) {
                try (FileChannel probe = FileChannel.open(file)) {
                    break;
                } catch (IOException releasing) {
                    Thread.sleep(50);
                }
            }
            try (SessionStore reopened = new SessionStore(program, alias, false)) {
                if ("normal".equals(mode)) {
                    assert "Saved".equals(reopened.initialTabs().get(0).name);
                } else {
                    assert Arrays.equals(original, reopened.contents());
                }
            }
        }
    }

    /** Script picker cancellation, invalid selection, success and startup cancellation. */
    private static final class Answers implements SessionStartup.Prompts {
        private final Path[] choices;
        private int index;
        private String lastError;

        Answers(Path... choices) {
            this.choices = choices;
        }

        public int missingDefault(Path path) {
            return CREATE;
        }

        public boolean openExisting(String error) {
            lastError = error;
            return index < choices.length;
        }

        public Path choose() {
            return choices[index++];
        }

        public int recovery(String source, long time) { throw new AssertionError("Unexpected recovery"); }
        public Path saveAs(boolean conversion) { throw new AssertionError(); }
        public boolean overwrite(Path file) { throw new AssertionError(); }
        public boolean convert(Path source) { throw new AssertionError(); }
        public void skipped(java.util.List<String> entries) { throw new AssertionError(); }
        public void error(String message) { throw new AssertionError(message); }
    }

    /** Test startup choices while another owner holds a session. */
    private static void startup(Path program, Path file, Path alias, Path other) throws Exception {
        Path ini = program.resolve("link-manager.ini");
        Files.deleteIfExists(ini);
        try (SessionManager manager = SessionServices.start(program, new Answers())) {
            assert manager.editor().tabs().get(0).name.equals("Default");
            assert !Files.exists(ini);
        }
        Path invalid = Files.write(program.resolve("invalid.xml"), "<bad/>".getBytes(StandardCharsets.UTF_8));
        Path missing = file.resolveSibling("unavailable.xml");
        Files.write(ini, Arrays.asList("; keep", "[session]", "startup=\"" + missing + "\""),
                StandardCharsets.UTF_8);
        byte[] settings = Files.readAllBytes(ini);
        Answers cancel = new Answers();
        assert SessionServices.start(program, cancel) == null;
        assert cancel.lastError.contains(missing.toString()) && !Files.exists(missing);
        assert SessionServices.start(program, new Answers(null, invalid)) == null;
        assert Arrays.equals(settings, Files.readAllBytes(ini));
        Files.delete(invalid);
        try (SessionManager manager = SessionServices.start(program, new Answers(null, file))) {
            assert StartupSettings.read(program).equals(file);
            assert Files.readAllLines(ini).contains("; keep");
            Answers locked = new Answers();
            assert SessionServices.start(program, locked) == null;
            assert locked.lastError.contains(file.toString()) && locked.lastError.contains("32");
            SessionEditor editor = manager.editor();
            editor.commands(0).renameTab("Pending");
            try (FileChannel reader = FileChannel.open(other)) {
                denied(() -> manager.open(other));
                assert manager.editor() == editor && editor.hasPendingChanges();
                assert StartupSettings.read(program).equals(file);
                denied(() -> Files.readAllBytes(file));
            }
            try (FileChannel writer = FileChannel.open(other, StandardOpenOption.WRITE)) {
                denied(() -> manager.open(other));
            }
            manager.open(alias);
            assert !manager.editor().hasPendingChanges();
            denied(() -> Files.readAllBytes(file));
            manager.open(other);
            Files.readAllBytes(file);
            assert StartupSettings.read(program).equals(other);
        }
    }

    /** A decision suffix can cross MAX_PATH even when the session and prepared file fit. */
    private static void longRollbackPath(Path root, Path file) throws Exception {
        StringBuilder name = new StringBuilder("nested");
        while (root.toString().length() + name.length() < 170) name.append('x');
        Path folder = Files.createDirectory(root.resolve(name.toString()));
        try (SessionFileLock lock = new SessionFileLock(file, false)) {
            byte[] original = lock.read();
            byte[] next = DefaultSessionFactory.contents();
            LegacyRollbackFixture.prepare(folder, lock, original, next);
            lock.writeVerified(next);
            new RollbackJournal(folder, lock).reconcile();
            assert Arrays.equals(original, lock.read());
            assert Files.notExists(folder.resolve("rollback-" + lock.identity() + ".prepared"));
            System.out.println("Long rollback path restored and retired");
        } finally {
            try (java.nio.file.DirectoryStream<Path> entries = Files.newDirectoryStream(folder)) {
                for (Path entry : entries) Files.delete(entry);
            }
            Files.delete(folder);
        }
    }

    /** Dispatch child roles or coordinate the ownership trials from the parent JVM. */
    public static void main(String[] args) throws Exception {
        if (!OwnershipCheck.class.desiredAssertionStatus()) {
            throw new AssertionError("Run with -ea");
        }
        if (args.length != 0) {
            child(Paths.get(args[0]), Paths.get(args[1]), args[2]);
            return;
        }
        Path root = Files.createTempDirectory("ownership ");
        Path program = Files.createDirectory(root.resolve("portable app"));
        try {
            Path file = Files.write(root.resolve("custom.xml"), DefaultSessionFactory.contents());
            longRollbackPath(root, file);
            // exFAT has case aliases but no hard links. Retain the stronger NTFS trials.
            boolean exfat = "exFAT".equalsIgnoreCase(Files.getFileStore(file).type());
            Path alias = exfat ? root.resolve("CUSTOM.XML") : Files.createLink(root.resolve("alias.xml"), file);
            assert Files.isSameFile(file, alias);
            System.out.println(exfat ? "Case alias only (exFAT)" : "Hard-link and case aliases");
            Path other = Files.write(root.resolve("other.xml"), DefaultSessionFactory.contents());
            if (!exfat) Files.createLink(root.resolve("extra.xml"), file);
            processes(program, file, alias, other);
            System.out.println("startup");
            startup(program, file, alias, other);
            try (SessionStore store = new SessionStore(program, file, false)) {
                SessionEditor editor = new SessionEditor(store.initialTabs(), store::save);
                editor.commands(0).renameTab("unsaved");
                byte[] old = store.contents();
                Path damaged;
                try (SessionFileLock lock = new SessionFileLock(other, false)) {
                    damaged = program.resolve("rollback-" + lock.identity() + ".prepared");
                }
                Files.write(damaged, new byte[]{1});
                denied(() -> new SessionStore(program, other, false).close());
                Files.delete(damaged);
                Files.delete(program.resolve("session.xml"));
                Files.delete(program.resolve("link-manager.ini"));
                Path offline = root.resolve("offline");
                Files.move(program, offline);
                denied(editor::save);
                assert editor.hasPendingChanges() && Arrays.equals(old, store.contents());
                Files.move(offline, program);
                SessionEditor.Revision confirmed = editor.revision();
                editor.commands(0).renameTab("Later");
                editor.save(confirmed);
                assert editor.hasPendingChanges();
                editor.undo();
                assert !editor.hasPendingChanges();
            }
            Files.move(other, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            System.out.println("Ownership checks passed: " + System.getProperty("java.runtime.version")
                    + " " + System.getProperty("os.arch") + " " + Files.getFileStore(file).type());
        } catch (Throwable failure) {
            failure.printStackTrace();
            throw failure;
        } finally {
            for (Path directory : new Path[]{program, root}) {
                if (Files.exists(directory)) {
                    try (java.nio.file.DirectoryStream<Path> files = Files.newDirectoryStream(directory)) {
                        for (Path entry : files) {
                            Files.delete(entry);
                        }
                    }
                    Files.delete(directory);
                }
            }
        }
    }
}
