package linkmanager.storage.session;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import linkmanager.application.session.SessionEditor;
import linkmanager.platform.windows.SessionFileLock;
import linkmanager.storage.xml.DefaultSessionFactory;
import linkmanager.storage.xml.SessionReader;

/** Faults and process exits at real transaction boundaries. No user files or application settings. */
public final class TransactionCheck {
    private static final String EDIT = "Edited \u2603 & <test>";
    private static final int HALTED = 73;

    private interface Operation {
        void run() throws Exception;
    }

    /** Require an injected failure to reach the caller so a false success cannot pass the trial. */
    private static void fails(Operation action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Expected storage failure");
        } catch (IOException expected) {
            assert expected.getMessage() != null;
        }
    }

    /** Prepare an editor with pending changes against the supplied store. */
    private static SessionEditor edit(SessionStore store) {
        SessionEditor editor = new SessionEditor(store.initialTabs(), store::save);
        editor.commands(0).renameTab(EDIT);
        return editor;
    }

    /** Deny the first request only. Retry must succeed without losing history. */
    private static void failure(Path root, String point) throws Exception {
        Path path = root.resolve("custom.xml");
        byte[] original = DefaultSessionFactory.contents();
        Files.write(path, original);
        SessionFileLock.WriteProbe probe = new SessionFileLock.WriteProbe() {
            private boolean armed = true;

            public void at(String stage) throws IOException {
                if (armed && stage.equals(point)) {
                    armed = false;
                    throw new IOException("Injected " + point);
                }
            }

            public int length(int requested) {
                if (armed && point.equals("short")) {
                    armed = false;
                    return requested / 2;
                }
                return requested;
            }
        };
        try (SessionStore store = new SessionStore(root, path, false, probe)) {
            SessionEditor editor = edit(store);
            fails(editor::save);
            assert editor.hasPendingChanges() && editor.canUndo();
            assert Arrays.equals(original, store.contents());
            editor.save();
            assert !editor.hasPendingChanges();
            editor.undo();
            assert editor.hasPendingChanges();
        }
        try (SessionStore store = new SessionStore(root, path, false)) {
            assert EDIT.equals(store.initialTabs().get(0).name);
        }
    }

    /** Halt without shutdown hooks, finally blocks or a chance to close the session. */
    private static void child(Path root, String boundary, boolean create) throws Exception {
        Path path = root.resolve(create ? "session.xml" : "custom.xml");
        try (SessionStore store = new SessionStore(root, path, create, point -> {
            if (point.equals(boundary)) {
                Runtime.getRuntime().halt(HALTED);
            }
            if ((boundary.startsWith("rollback-") || boundary.startsWith("restor"))
                    && point.equals("before-commit")) {
                throw new IOException("Force rollback");
            }
        })) {
            if (!create) {
                edit(store).save();
            }
        }
        throw new AssertionError("Missed boundary " + boundary);
    }

    /** Launch a disposable child and verify it stopped at the requested persistence boundary. */
    private static void halt(Path root, String boundary, boolean create) throws Exception {
        Process process = new ProcessBuilder(Paths.get(System.getProperty("java.home"), "bin", "java.exe")
                .toString(), "-ea", "-cp", System.getProperty("java.class.path"),
                TransactionCheck.class.getName(), root.toString(), boundary, Boolean.toString(create))
                .inheritIO().start();
        try {
            if (!process.waitFor(25, TimeUnit.SECONDS) || process.exitValue() != HALTED) {
                throw new AssertionError("Failed child " + boundary);
            }
        } finally {
            process.destroyForcibly();
        }
    }

    /** Locate the transaction database belonging to this trial alone. */
    private static Path database(Path root) {
        return root.resolve("link-manager-transactions.db");
    }

    /** Access the ledger directly for controlled fault injection and inspection. */
    private static Connection connect(Path root) throws Exception {
        return DriverManager.getConnection("jdbc:sqlite:" + database(root));
    }

    /** Verify restoration or commit, independent candidate publication and idempotent reopen. */
    private static void interruption(Path root, String point) throws Exception {
        Path path = root.resolve("custom.xml");
        byte[] prior = DefaultSessionFactory.contents();
        Files.write(path, prior);
        halt(root, point, false);
        boolean committed = point.equals("committed");
        if (point.equals("written") || point.equals("marked")) {
            Path other = Files.createDirectory(root.resolve("independent"));
            fails(() -> new SessionStore(other, path, false).close());
            Files.delete(other);
        }
        for (int i = 0; i < 2; i++) {
            try (SessionStore store = new SessionStore(root, path, false)) {
                if (committed) {
                    assert EDIT.equals(store.initialTabs().get(0).name);
                } else {
                    assert Arrays.equals(prior, store.contents());
                }
            }
        }
        try (Connection db = connect(root); Statement sql = db.createStatement();
                ResultSet result = sql.executeQuery("SELECT snapshot FROM interrupted")) {
            if (!committed) {
                assert result.next();
                assert EDIT.equals(SessionReader.read(new ByteArrayInputStream(result.getBytes(1))).get(0).name);
            }
            assert !result.next();
        }
    }

    /** Model a lost unflushed suffix during forward write or restoration, retaining the durable marker. */
    private static void powerLoss(Path root, boolean restoring) throws Exception {
        Path path = root.resolve("custom.xml");
        byte[] prior = DefaultSessionFactory.contents();
        Files.write(path, prior);
        halt(root, restoring ? "rollback-marked" : "written", false);
        byte[] proposed = Files.readAllBytes(path);
        assert proposed[0] == 0;
        int split = Math.min(prior.length, proposed.length) / 2;
        byte[] disk = restoring ? proposed.clone() : prior.clone();
        System.arraycopy(restoring ? prior : proposed, 1, disk, 1, split - 1);
        disk[0] = 0;
        assert !Arrays.equals(disk, proposed);
        Files.write(path, disk);
        try (SessionStore reopened = new SessionStore(root, path, false)) {
            assert Arrays.equals(prior, reopened.contents());
        }
        assert Arrays.equals(prior, Files.readAllBytes(path));
        try (Connection db = connect(root); Statement sql = db.createStatement();
                ResultSet result = sql.executeQuery("SELECT snapshot FROM interrupted")) {
            assert result.next();
            assert EDIT.equals(SessionReader.read(new ByteArrayInputStream(result.getBytes(1))).get(0).name);
            assert !result.next();
        }
    }

    /** Simulate independently lost metadata, foreign data, corruption and a second portable origin. */
    private static void divergent(Path root) throws Exception {
        Path path = root.resolve("custom.xml");
        byte[] prior = DefaultSessionFactory.contents();
        Files.write(path, prior);
        halt(root, "before-commit", false);
        byte[] undecided = Files.readAllBytes(path);
        Path offline = root.resolve("offline.db");
        Files.move(database(root), offline);
        fails(() -> new SessionStore(root, path, false).close());
        assert Arrays.equals(undecided, Files.readAllBytes(path));
        Path other = Files.createDirectory(root.resolve("other"));
        try (SessionStore store = new SessionStore(other, path, false)) {
            assert EDIT.equals(store.initialTabs().get(0).name);
        }
        Files.delete(other);
        Files.move(offline, database(root));
        byte[] foreign = DefaultSessionFactory.contents();
        Files.write(path, foreign);
        fails(() -> new SessionStore(root, path, false).close());
        assert Arrays.equals(foreign, Files.readAllBytes(path));
        Files.write(path, undecided);
        try (Connection db = connect(root); Statement sql = db.createStatement()) {
            sql.executeUpdate("UPDATE saves SET priorHash=zeroblob(32)");
        }
        fails(() -> new SessionStore(root, path, false).close());
        assert Arrays.equals(undecided, Files.readAllBytes(path));
    }

    /** Check whether an interrupted exclusive creation should survive or be removed on reopen. */
    private static void creation(Path root, String point) throws Exception {
        Path path = root.resolve("session.xml");
        halt(root, point, true);
        if (point.equals("committed")) {
            try (SessionStore store = new SessionStore(root, path, false)) {
                assert store.initialTabs().get(0).name.equals("Default");
            }
        } else {
            fails(() -> new SessionStore(root, path, false).close());
            assert Files.exists(path) == point.equals("created");
            if (!Files.exists(path)) {
                try (SessionStore retry = new SessionStore(root, path, true)) {
                    assert retry.initialTabs().get(0).name.equals("Default");
                }
            }
        }
    }

    /** Simulate the target device losing an already flushed write after the decision. */
    private static void lostCommit(Path root) throws Exception {
        Path path = root.resolve("custom.xml");
        byte[] prior = DefaultSessionFactory.contents();
        Files.write(path, prior);
        halt(root, "committed", false);
        byte[] committed = Files.readAllBytes(path);
        Files.write(path, prior);
        fails(() -> new SessionStore(root, path, false).close());
        assert Arrays.equals(prior, Files.readAllBytes(path));
        Files.write(path, committed);
        try (SessionStore store = new SessionStore(root, path, false)) {
            assert Arrays.equals(committed, store.contents());
        }
    }

    /** A failed rollback must fence further writes until restoration can be verified. */
    private static void blocked(Path root) throws Exception {
        Path path = root.resolve("custom.xml");
        byte[] prior = DefaultSessionFactory.contents();
        Files.write(path, prior);
        try (SessionStore store = new SessionStore(root, path, false, point -> {
            if (point.equals("before-commit") || point.equals("rollback-before-write")) {
                throw new IOException("Device unavailable");
            }
        })) {
            SessionEditor editor = edit(store);
            fails(editor::save);
            assert editor.hasPendingChanges();
            fails(editor::save);
            assert editor.hasPendingChanges();
            fails(() -> Files.readAllBytes(path));
        }
        try (SessionStore store = new SessionStore(root, path, false)) {
            assert Arrays.equals(prior, store.contents());
        }
    }

    /** Compare both sides of an interruption with a shorter after image and a replaced object. */
    private static void replacement(Path root) throws Exception {
        Path path = root.resolve("custom.xml");
        byte[] prior = Arrays.copyOf(DefaultSessionFactory.contents(), 8192);
        Arrays.fill(prior, DefaultSessionFactory.contents().length, prior.length, (byte) ' ');
        Files.write(path, prior);
        halt(root, "body-flush", false);
        Path original = root.resolve("renamed.xml");
        Files.move(path, original);
        byte[] replacement = DefaultSessionFactory.contents();
        Files.write(path, replacement);
        fails(() -> new SessionStore(root, path, false).close());
        assert Arrays.equals(replacement, Files.readAllBytes(path));
        try (SessionStore store = new SessionStore(root, original, false)) {
            assert Arrays.equals(prior, store.contents());
        }
    }

    /** A delayed checkpoint cannot reverse the decision or lose edits made after confirmation. */
    private static void checkpoint(Path root) throws Exception {
        Path path = Files.write(root.resolve("custom.xml"), DefaultSessionFactory.contents());
        try (SessionStore store = new SessionStore(root, path, false, point -> {
            if (point.equals("committed")) {
                throw new IOException("Checkpoint unavailable");
            }
        })) {
            SessionEditor editor = edit(store);
            editor.save();
            assert !editor.hasPendingChanges() && store.warning() != null;
            editor.commands(0).renameTab("Second");
            editor.save();
        }
        try (SessionStore store = new SessionStore(root, path, false)) {
            assert store.initialTabs().get(0).name.equals("Second");
        }
        try (Connection db = connect(root); Statement sql = db.createStatement();
                ResultSet rows = sql.executeQuery("SELECT revision,digest FROM commits")) {
            assert rows.next() && rows.getInt(1) == 2;
            assert Arrays.equals(rows.getBytes(2), java.security.MessageDigest.getInstance("SHA-256")
                    .digest(Files.readAllBytes(path)));
            assert !rows.next();
        }
    }

    /** Two owners share ledger publication but never wait on a target under the metadata gate. */
    private static void concurrent(Path root) throws Exception {
        Path a = Files.write(root.resolve("a.xml"), DefaultSessionFactory.contents());
        Path b = Files.write(root.resolve("b.xml"), DefaultSessionFactory.contents());
        try (SessionStore first = new SessionStore(root, a, false);
                SessionStore second = new SessionStore(root, b, false)) {
            SessionEditor one = edit(first);
            SessionEditor two = edit(second);
            java.util.concurrent.FutureTask<Void> task = new java.util.concurrent.FutureTask<>(() -> {
                one.save();
                return null;
            });
            new Thread(task, "first-save").start();
            two.save();
            task.get(10, TimeUnit.SECONDS);
            assert !one.hasPendingChanges() && !two.hasPendingChanges();
        }
    }

    /** Give each trial independent files so earlier crash records cannot influence its result. */
    private static void isolated(String label, Trial trial) throws Exception {
        Path root = Files.createTempDirectory("save check ");
        try {
            trial.run(root);
            System.out.println("Passed " + label);
        } finally {
            try (java.nio.file.DirectoryStream<Path> entries = Files.newDirectoryStream(root)) {
                for (Path entry : entries) {
                    Files.delete(entry);
                }
            }
            Files.delete(root);
        }
    }

    private interface Trial {
        void run(Path root) throws Exception;
    }

    /** Run the fault matrix in the parent process or interrupt one operation in a child. */
    public static void main(String[] args) throws Exception {
        if (!TransactionCheck.class.desiredAssertionStatus()) {
            throw new AssertionError("Run with -ea");
        }
        boolean imagesOnly = args.length == 1 && "--power-loss".equals(args[0]);
        if (args.length > 0 && !imagesOnly) {
            child(Paths.get(args[0]), args[1], Boolean.parseBoolean(args[2]));
            return;
        }
        isolated("power loss during write", root -> powerLoss(root, false));
        isolated("power loss during rollback", root -> powerLoss(root, true));
        if (imagesOnly) return;
        for (String point : new String[]{"stage", "prepared", "before-write", "marked", "body-flush", "short", "written",
                "flush", "verified", "before-commit"}) {
            isolated("failure " + point, root -> failure(root, point));
        }
        for (String point : new String[]{"prepared", "marked", "written", "body-flush", "flush", "verified", "before-commit",
                "restoring", "rollback-marked", "rollback-written", "rollback-body-flush", "rollback-flush", "restored", "committed"}) {
            isolated("halt " + point, root -> interruption(root, point));
        }
        for (String point : new String[]{"intent", "created", "prepared", "marked", "written", "committed"}) {
            isolated("create " + point, root -> creation(root, point));
        }
        isolated("failed restoration", TransactionCheck::blocked);
        isolated("deferred checkpoint", TransactionCheck::checkpoint);
        isolated("concurrent saves", TransactionCheck::concurrent);
        isolated("committed target lost", TransactionCheck::lostCommit);
        isolated("identity replacement", TransactionCheck::replacement);
        isolated("independent storage", TransactionCheck::divergent);
    }
}
