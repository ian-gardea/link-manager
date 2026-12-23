package linkmanager.storage.session;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import linkmanager.SessionServices;
import linkmanager.application.session.SessionEditor;
import linkmanager.application.session.SessionLifecycle;
import linkmanager.application.session.SessionManager;
import linkmanager.storage.ledger.RecoveryLedger;
import linkmanager.storage.recovery.RecoveryOwner;
import linkmanager.storage.recovery.RecoveryStore;
import linkmanager.storage.settings.StartupSettings;
import linkmanager.storage.xml.DefaultSessionFactory;
import static linkmanager.application.session.SessionLifecycle.Action.*;
import static linkmanager.application.session.SessionLifecycle.Decision.CANCEL;
import static linkmanager.application.session.SessionLifecycle.Decision.CLEAN;
import static linkmanager.application.session.SessionLifecycle.Decision.DISCARD;

/** Scripted runtime prompts with actual exclusive files and program-local decisions. */
public final class LifecycleCheck {
    private final SessionManager manager;
    private int activeWarnings;
    private final StartupCheck.Script prompts = new StartupCheck.Script() {
        public boolean replaceActive(Path path) {
            activeWarnings++;
            return overwrite(path);
        }
    };

    private LifecycleCheck(Path program) {
        manager = SessionServices.manager(program);
    }

    private boolean run(SessionLifecycle.Action action, SessionLifecycle.Decision decision,
            Path... choices) throws IOException {
        prompts.choices.addAll(Arrays.asList(choices));
        return SessionLifecycle.run(manager, action, manager.editor().revision(), decision, prompts, s -> { });
    }

    /** Verify rejection leaves the original session available to the caller. */
    private void rejected(SessionLifecycle.Action action, Path path) throws IOException {
        SessionEditor before = manager.editor();
        try {
            run(action, DISCARD, path);
            throw new AssertionError(path);
        } catch (IOException expected) {
            assert manager.editor() == before && before.canUndo() && before.hasPendingChanges();
        }
    }

    /** Supply --aliases when the host permits hard links. */
    public static void main(String[] args) throws Exception {
        if (args.length == 2) {
            child(Paths.get(args[0]), args[1]);
            throw new AssertionError("Missed interruption");
        }
        Path program = Files.createTempDirectory("runtime sessions ");
        new LifecycleCheck(program).exercise(program, args.length > 0);
        interrupt("before-commit");
        interrupt("committed");
        System.out.println("Lifecycle passed, aliases=" + (args.length > 0));
    }

    /** Kill a real runtime destination write while the old owner has an eligible capture. */
    private static void child(Path program, String boundary) throws Exception {
        Path local = program.resolve("session.xml");
        try (SessionStore source = new SessionStore(program, local, true);
                RecoveryOwner owner = new RecoveryOwner(program)) {
            RecoveryStore recovery = new RecoveryStore(program);
            SessionEditor editor = new SessionEditor(source.initialTabs(), source::save);
            String id = editor.revision().generation;
            recovery.register(owner.id(), id, local, source.identity(), source.contents(), editor.tabs());
            editor.commands(0).renameTab("Pending");
            recovery.publish(id, 1, recovery.stage(editor.tabs()));
            SessionDestination destination = new SessionDestination(program, point -> {
                if (point.equals(boundary)) {
                    Runtime.getRuntime().halt(73);
                }
            });
            destination.switchTo(source, program.resolve("destination.xml"), null, id,
                    UUID.randomUUID().toString(), p -> true, p -> true);
        }
    }

    /** Stop a child at the named boundary and examine the durable outcome from a fresh process. */
    private static void interrupt(String boundary) throws Exception {
        Path program = Files.createTempDirectory("runtime interruption ");
        Path target = program.resolve("destination.xml");
        byte[] prior = DefaultSessionFactory.contents();
        Files.write(target, prior);
        Process process = new ProcessBuilder(Paths.get(System.getProperty("java.home"), "bin", "java.exe").toString(),
                "-ea", "-cp", System.getProperty("java.class.path"), LifecycleCheck.class.getName(),
                program.toString(), boundary).inheritIO().start();
        try {
            assert process.waitFor(25, TimeUnit.SECONDS) && process.exitValue() == 73;
        } finally {
            process.destroyForcibly();
        }
        boolean committed = boundary.equals("committed");
        assert StartupSettings.read(program).equals(committed ? target : program.resolve("session.xml"));
        try (SessionStore reopened = new SessionStore(program, target, false)) {
            assert Arrays.equals(prior, reopened.contents()) != committed;
        }
        assert new RecoveryLedger(program).candidates().size() == (committed ? 0 : 1);
    }

    /** Exercise runtime file commands with scripted decisions and optional filesystem aliases. */
    private void exercise(Path program, boolean aliases) throws Exception {
        Path local = Files.write(program.resolve("session.xml"), DefaultSessionFactory.contents());
        Path alias = aliases ? Files.createLink(program.resolve("alias.xml"), local) : local;
        Path other = program.resolve("other \u03a9.xml");
        Path bad = Files.write(program.resolve("bad.xml"), new byte[]{0});
        Path legacy = Files.write(program.resolve("legacy.xml"), "<Session/>".getBytes("UTF-8"));
        manager.open(local);
        assert run(SAVE, CLEAN);
        SessionEditor first = manager.editor();
        first.commands(0).renameTab("Pending");
        failures(program, local, other);
        assert !run(NEW, CANCEL);
        assert !run(EXIT, CANCEL);
        assert !run(SAVE, CANCEL);
        assert !run(OPEN, DISCARD, StartupCheck.CANCEL_PICKER);
        assert !run(NEW, DISCARD, StartupCheck.CANCEL_PICKER);
        rejected(OPEN, bad);
        // The native reader must refuse oversized input without retiring a dirty editor.
        Path oversized = program.resolve("oversized.xml");
        long size = linkmanager.application.port.SessionLimits.MAX_BYTES + 1L;
        try (java.io.RandomAccessFile file = new java.io.RandomAccessFile(oversized.toFile(), "rw")) {
            file.setLength(size);
        }
        rejected(OPEN, oversized);
        assert manager.path().equals(local) && Files.size(oversized) == size;
        Files.delete(oversized);
        rejected(OPEN, other);
        rejected(NEW, program.resolve("missing/file.xml"));
        try (SessionStore locked = SessionStore.reserve(program, bad)) {
            rejected(OPEN, bad);
            rejected(NEW, bad);
        }
        prompts.replacements.add(false);
        assert !run(NEW, DISCARD, alias);
        assert activeWarnings == 1 && manager.editor() == first && first.hasPendingChanges();
        assert StartupSettings.read(program).equals(local);
        assert !run(OPEN, SessionLifecycle.Decision.SAVE, StartupCheck.CANCEL_PICKER);
        assert !first.hasPendingChanges() && first.canUndo();
        first.undo();
        assert first.hasPendingChanges();
        assert run(OPEN, DISCARD, alias);
        assert manager.editor() != first && !manager.editor().canUndo();
        assert manager.editor().tabs().get(0).name.equals("Pending");
        if (aliases) {
            boolean removed = false;
            try {
                Files.delete(alias);
                removed = true;
            } catch (java.nio.file.FileSystemException protectedName) {
                System.out.println("Alias removal blocked by filesystem: " + protectedName.getReason());
            }
            if (removed) {
                byte[] replacement = DefaultSessionFactory.contents();
                Files.write(alias, replacement, java.nio.file.StandardOpenOption.CREATE_NEW);
                manager.editor().commands(0).renameTab("Uncommitted");
                try {
                    manager.editor().save();
                    throw new AssertionError("Save ignored rebound alias");
                } catch (IOException expected) {
                    assert manager.editor().hasPendingChanges();
                    assert java.util.Arrays.equals(replacement, Files.readAllBytes(alias));
                }
                manager.editor().undo();
                System.out.println("Rejected Save after alias replacement");
            }
        }
        prompts.replacements.add(true);
        assert run(NEW, CLEAN, local);
        assert activeWarnings == 2 && manager.editor().tabs().size() == 1;
        assert manager.editor().tabs().get(0).name.equals("Default");
        manager.editor().commands(0).renameTab("Before New");
        assert run(NEW, SessionLifecycle.Decision.SAVE, other);
        assert StartupSettings.read(program).equals(other);
        assert new String(Files.readAllBytes(local), "UTF-8").contains("Before New");
        manager.editor().commands(0).renameTab("Provisional");
        prompts.replacements.add(false);
        assert !run(NEW, DISCARD, local);
        assert !run(OPEN, DISCARD, legacy);
        assert manager.editor().hasPendingChanges();
        prompts.convert = true;
        prompts.replacements.add(true);
        assert run(OPEN, DISCARD, legacy, local);
        assert new String(Files.readAllBytes(legacy), "UTF-8").equals("<Session/>");
        assert manager.path().equals(local) && !manager.editor().canUndo();
        prompts.replacements.add(true);
        assert run(NEW, CLEAN, other);
        manager.editor().commands(0).renameTab("Saved on exit");
        assert run(EXIT, SessionLifecycle.Decision.SAVE);
        assert new String(Files.readAllBytes(other), "UTF-8").contains("Saved on exit");
        manager.open(other);
        manager.editor().commands(0).renameTab("Discard");
        assert run(EXIT, DISCARD);
        assert RecoveryOwner.claimNext(program) == null && prompts.offers == 0;
        manager.open(local);
        assert run(EXIT, CLEAN);
    }

    /** Reject a pending Save, a durable discard and the generation exchange after XML flush. */
    private void failures(Path program, Path local, Path other) throws Exception {
        SessionEditor first = manager.editor();
        try (java.sql.Connection db = java.sql.DriverManager.getConnection(
                "jdbc:sqlite:" + program.resolve("link-manager-transactions.db"));
                java.sql.Statement sql = db.createStatement()) {
            sql.execute("CREATE TRIGGER deny BEFORE INSERT ON saves BEGIN SELECT RAISE(ABORT,'save'); END");
            for (SessionLifecycle.Action action : SessionLifecycle.Action.values()) {
                try {
                    run(action, SessionLifecycle.Decision.SAVE);
                    throw new AssertionError(action);
                } catch (IOException expected) {
                    assert first.hasPendingChanges() && manager.editor() == first;
                }
            }
            sql.execute("DROP TRIGGER deny");
            sql.execute("CREATE TRIGGER deny BEFORE DELETE ON generations BEGIN SELECT RAISE(ABORT,'exit'); END");
            try {
                run(EXIT, DISCARD);
                throw new AssertionError("Discard unexpectedly succeeded");
            } catch (IOException expected) {
                assert manager.editor() == first;
            }
            sql.execute("DROP TRIGGER deny");
            sql.execute("CREATE TRIGGER deny BEFORE UPDATE OF generation ON generations"
                    + " BEGIN SELECT RAISE(ABORT,'switch'); END");
            rejected(NEW, other);
            assert !Files.exists(other);
            byte[] original = Files.readAllBytes(Files.write(other, new byte[]{1, 2, 3}));
            prompts.replacements.add(true);
            rejected(NEW, other);
            assert Arrays.equals(original, Files.readAllBytes(other));
            Files.delete(other);
            assert StartupSettings.read(program).equals(local);
            sql.execute("DROP TRIGGER deny");
        }
    }
}
