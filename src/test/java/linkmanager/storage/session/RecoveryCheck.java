package linkmanager.storage.session;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import linkmanager.SessionServices;
import linkmanager.application.session.SessionEditor;
import linkmanager.application.session.SessionManager;
import linkmanager.model.Link;
import linkmanager.model.Section;
import linkmanager.model.Tab;
import linkmanager.storage.ledger.RecoveryLedger;
import linkmanager.storage.recovery.RecoveryOwner;
import linkmanager.storage.recovery.RecoveryStore;
import linkmanager.storage.settings.StartupSettings;
import linkmanager.storage.xml.DefaultSessionFactory;
import linkmanager.storage.xml.SessionReader;
import linkmanager.storage.xml.SessionWriter;

/** Windows integration trials. All sources, settings, owners and ledgers are disposable fixtures. */
public final class RecoveryCheck {
    private static final long LIMIT = TimeUnit.SECONDS.toNanos(10);

    /** Find the current candidate for one generation without relying on global publication order. */
    private static RecoveryLedger.Image latest(Path program, String generation) throws Exception {
        RecoveryLedger ledger = new RecoveryLedger(program);
        for (RecoveryLedger.Candidate candidate : ledger.candidates()) {
            RecoveryLedger.Image image = ledger.read(candidate);
            if (image != null && generation.equals(image.generation)) {
                return image;
            }
        }
        return null;
    }

    /** Wait for durable publication within the measured recovery deadline. */
    private static RecoveryLedger.Image await(Path program, SessionEditor.Revision revision,
            long start) throws Exception {
        do {
            RecoveryLedger.Image result = latest(program, revision.generation);
            if (result != null && result.revision >= revision.number) {
                long elapsed = System.nanoTime() - start;
                assert elapsed <= LIMIT;
                System.out.println("Published revision " + result.revision + " in "
                        + TimeUnit.NANOSECONDS.toMillis(elapsed) + " ms");
                return result;
            }
            Thread.sleep(60);
        } while (System.nanoTime() - start < LIMIT);
        throw new AssertionError("Missed capture deadline");
    }

    /** Decode the actual stored bytes so assertions cover payload content as well as metadata. */
    private static List<Tab> decode(RecoveryLedger.Image image) throws IOException {
        return SessionReader.read(new ByteArrayInputStream(image.xml));
    }

    /** Rejected switches must have no durable side effects. */
    private static void lifecycle(Path program, Path source) throws Exception {
        byte[] original = Files.readAllBytes(source);
        Path ini = program.resolve("link-manager.ini");
        try (SessionManager manager = SessionServices.manager(program)) {
            manager.open(source);
            byte[] settings = Files.readAllBytes(ini);
            SessionEditor editor = manager.editor();
            assert editor.revision().number == 0;
            editor.edit(tabs -> { });
            assert editor.revision().number == 0;
            long start = System.nanoTime();
            editor.commands(0).renameTab("First & pending");
            SessionEditor.Revision first = editor.revision();
            RecoveryLedger.Image capture = await(program, first, start);
            assert decode(capture).equals(first.tabs);
            assert capture.source.equals(source.toString());
            assert Arrays.equals(capture.base, java.security.MessageDigest.getInstance("SHA-256").digest(original));
            assert RecoveryOwner.claimNext(program) == null;
            try {
                manager.open(program.resolve("absent.xml"));
                throw new AssertionError("Opened missing file");
            } catch (IOException expected) {
                assert latest(program, first.generation).id.equals(capture.id);
                assert Arrays.equals(settings, Files.readAllBytes(ini));
            }
            editor.undo();
            assert editor.revision().number == 2 && !editor.hasPendingChanges();
            long deadline = System.nanoTime() + LIMIT;
            while (latest(program, first.generation) != null && System.nanoTime() < deadline) {
                Thread.sleep(40);
            }
            assert latest(program, first.generation) == null;
            new RecoveryLedger(program).publish(first.generation, first.number, capture.xml);
            assert latest(program, first.generation) == null;
            editor.commands(0).renameTab("Discard");
            await(program, editor.revision(), System.nanoTime());
            manager.open(source);
            assert latest(program, first.generation) == null;
            assert !manager.editor().revision().generation.equals(first.generation);
            new RecoveryLedger(program).publish(first.generation, 99, capture.xml);
            assert latest(program, first.generation) == null;
        }
        assert Arrays.equals(original, Files.readAllBytes(source));
    }

    /** A later capture must survive an earlier confirmed save and receive the new base digest. */
    private static void saveRace(Path program, Path source) throws Exception {
        try (SessionManager manager = SessionServices.manager(program)) {
            manager.open(source);
            SessionEditor editor = manager.editor();
            editor.commands(0).renameTab("Confirmed");
            SessionEditor.Revision confirmed = editor.revision();
            editor.commands(0).renameTab("Newer");
            RecoveryLedger.Image newer = await(program, editor.revision(), System.nanoTime());
            editor.save(confirmed);
            RecoveryLedger.Image retained = latest(program, confirmed.generation);
            assert retained.id.equals(newer.id) && !Arrays.equals(retained.base, newer.base);
            assert editor.hasPendingChanges();
            new RecoveryLedger(program).publish(confirmed.generation, confirmed.number,
                    SessionWriter.encode(confirmed.tabs));
            assert latest(program, confirmed.generation).revision == 2;
            editor.save();
            assert latest(program, confirmed.generation) == null;
            assert !editor.hasPendingChanges();
            editor.undoAll();
            assert editor.revision().number == 3 && editor.hasPendingChanges();
            await(program, editor.revision(), System.nanoTime());
        }
        assert new RecoveryLedger(program).candidates().isEmpty();
    }

    /** Inject a publication failure inside SQLite, after replacement starts. */
    private static void retry(Path program, Path source) throws Exception {
        try (SessionManager manager = SessionServices.manager(program)) {
            manager.open(source);
            AtomicReference<String> error = new AtomicReference<>();
            manager.onNotification(error::set);
            SessionEditor editor = manager.editor();
            editor.commands(0).renameTab("Prior");
            RecoveryLedger.Image prior = await(program, editor.revision(), System.nanoTime());
            try (Connection db = connection(program); Statement sql = db.createStatement()) {
                sql.execute("CREATE TRIGGER fail_capture BEFORE INSERT ON captures BEGIN"
                        + " SELECT RAISE(ABORT,'test publication denial'); END");
                editor.commands(0).renameTab("Retry");
                long deadline = System.nanoTime() + LIMIT;
                while (error.get() == null && System.nanoTime() < deadline) {
                    Thread.sleep(50);
                }
                assert error.get() != null;
                assert latest(program, editor.revision().generation).id.equals(prior.id);
                sql.execute("DROP TRIGGER fail_capture");
            }
            assert decode(await(program, editor.revision(), System.nanoTime())).equals(editor.tabs());
        }
    }

    /** Open the disposable ledger directly for fault injection. */
    private static Connection connection(Path program) throws Exception {
        return DriverManager.getConnection("jdbc:sqlite:" + program.resolve("link-manager-transactions.db"));
    }

    /** Terminate with an uncommitted deletion of the last complete capture. */
    private static void child(Path program, Path source) throws Exception {
        try (SessionManager manager = SessionServices.manager(program)) {
            manager.open(source);
            SessionEditor editor = manager.editor();
            editor.commands(0).renameTab("Orphan");
            await(program, editor.revision(), System.nanoTime());
            System.out.println("ready");
            System.out.flush();
            System.in.read();
            try (Connection db = connection(program); Statement sql = db.createStatement()) {
                sql.execute("BEGIN IMMEDIATE");
                sql.execute("DELETE FROM captures");
                Runtime.getRuntime().halt(73);
            }
        }
    }

    /** Reclaim a terminated owner's image and check that unfinished work did not replace it. */
    private static void orphan(Path program, Path source, Path other) throws Exception {
        Process child = new ProcessBuilder(Paths.get(System.getProperty("java.home"), "bin", "java.exe").toString(),
                "-ea", "-cp", System.getProperty("java.class.path"), RecoveryCheck.class.getName(),
                program.toString(), source.toString()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try (SessionManager live = SessionServices.manager(program);
                java.io.BufferedReader output = new java.io.BufferedReader(
                        new java.io.InputStreamReader(child.getInputStream()))) {
            live.open(other);
            live.editor().commands(0).renameTab("Live");
            RecoveryLedger.Image own = await(program, live.editor().revision(), System.nanoTime());
            long deadline = System.nanoTime() + LIMIT;
            boolean ready = false;
            while (!ready && System.nanoTime() < deadline) {
                if (output.ready()) {
                    ready = "ready".equals(output.readLine());
                } else {
                    Thread.sleep(50);
                }
            }
            assert ready && new RecoveryLedger(program).candidates().size() == 2;
            assert RecoveryOwner.claimNext(program) == null;
            child.getOutputStream().close();
            assert child.waitFor(20, TimeUnit.SECONDS) && child.exitValue() == 73;
            try (RecoveryOwner.Claim claim = RecoveryOwner.claimNext(program)) {
                assert claim != null && decode(claim.image).get(0).name.equals("Orphan");
                assert RecoveryOwner.claimNext(program) == null;
            }
            try (RecoveryOwner.Claim claim = RecoveryOwner.claimNext(program)) {
                assert claim != null;
                new RecoveryLedger(program).discard(claim.image.generation);
            }
            assert latest(program, own.generation).id.equals(own.id);
        } finally {
            child.destroyForcibly();
        }
    }

    /** Test failed discard and a committed switch with temporarily unavailable INI. */
    private static void switchDecision(Path program, Path source, Path other) throws Exception {
        RecoveryLedger ledger = new RecoveryLedger(program);
        try (SessionManager manager = SessionServices.manager(program)) {
            manager.open(source);
            manager.editor().commands(0).renameTab("Pending");
            RecoveryLedger.Image prior = await(program, manager.editor().revision(), System.nanoTime());
            try (Connection db = connection(program); Statement sql = db.createStatement()) {
                sql.execute("CREATE TRIGGER deny_switch BEFORE DELETE ON captures BEGIN"
                        + " SELECT RAISE(ABORT,'test discard failure'); END");
                try {
                    manager.open(other);
                    throw new AssertionError("Switch succeeded despite failed retirement");
                } catch (IOException expected) {
                    assert manager.path().equals(source) && manager.editor().hasPendingChanges();
                    assert latest(program, prior.generation).id.equals(prior.id);
                    assert StartupSettings.read(program).equals(source);
                }
                sql.execute("DROP TRIGGER deny_switch");
            }
            AtomicReference<String> warning = new AtomicReference<>();
            manager.onNotification(warning::set);
            try (linkmanager.platform.windows.SessionFileLock denied =
                    new linkmanager.platform.windows.SessionFileLock(program.resolve("link-manager.ini"), false)) {
                manager.open(other);
                assert warning.get() != null;
                assert ledger.pendingPath().equals(other);
                assert StartupSettings.read(program).equals(other);
                assert ledger.candidates().isEmpty();
            }
            ledger.materialize(null, selected -> StartupSettings.remember(program, selected));
            assert ledger.pendingPath() == null && StartupSettings.read(program).equals(other);
        }
    }

    /** Construct the larger XML fixture used to measure publication under load. */
    private static byte[] workload() throws Exception {
        List<Tab> tabs = new ArrayList<>();
        for (int t = 0; t < 20; t++) {
            List<Section> sections = new ArrayList<>();
            for (int s = 0; s < 5; s++) {
                List<Link> links = new ArrayList<>();
                String id = t + "-" + s;
                for (int n = 0; n < 50; n++) {
                    links.add(new Link(id + "-" + n, "Website " + n, "WEB", "https://example.org/?a=1&b=2",
                            Collections.emptyList(), null));
                }
                sections.add(new Section(id, "Section " + s, links));
            }
            tabs.add(new Tab("tab" + t, "Tab " + t, false, "CUSTOM", sections));
        }
        return SessionWriter.encode(tabs);
    }

    /** Simulate loss of control at the decision boundary with a newer capture already staged. */
    private static final class Interruption extends Error {
        private static final long serialVersionUID = 1L;
    }

    private static void decision(Path program, Path source, boolean commit, boolean undo, boolean newer)
            throws Exception {
        byte[] original = DefaultSessionFactory.contents();
        Files.write(source, original);
        RecoveryStore recovery = new RecoveryStore(program);
        RecoveryLedger ledger = new RecoveryLedger(program);
        AtomicReference<SessionEditor> current = new AtomicReference<>();
        try (RecoveryOwner owner = new RecoveryOwner(program)) {
            try (SessionStore store = new SessionStore(program, source, false, point -> {
                SessionEditor editor = current.get();
                if (point.equals("prepared") && newer) {
                    if (undo) {
                        editor.undo();
                    } else {
                        editor.commands(0).renameTab("Newer than Save");
                    }
                    SessionEditor.Revision sample = editor.revision();
                    recovery.publish(sample.generation, sample.number, recovery.stage(sample.tabs));
                }
                if (point.equals(commit ? "committed" : "before-commit")) {
                    throw new Interruption();
                }
            })) {
                SessionEditor editor = new SessionEditor(store.initialTabs(), store::save);
                current.set(editor);
                recovery.register(owner.id(), editor.revision().generation, source, store.identity(),
                        original, editor.tabs());
                editor.commands(0).renameTab("Confirmed");
                editor.save();
                throw new AssertionError("Missed decision boundary");
            } catch (Interruption expected) {
                assert ledger.candidates().isEmpty();
            }
            try (SessionStore reopened = new SessionStore(program, source, false)) {
                assert reopened.initialTabs().get(0).name.equals(commit ? "Confirmed" : "Default");
            }
            SessionEditor.Revision sample = current.get().revision();
            RecoveryLedger.Image image = latest(program, sample.generation);
            boolean pending = newer ? !undo || commit : !commit;
            assert (image != null) == pending;
            if (pending) {
                assert image.revision == sample.number && decode(image).equals(sample.tabs);
            }
            ledger.discard(sample.generation);
        }
    }

    /** A v1 database retains its old interrupted-save handoff when the schema upgrades. */
    private static void migration(Path program) throws Exception {
        try (Connection db = connection(program); Statement sql = db.createStatement()) {
            sql.execute("DROP TABLE captures");
            sql.execute("DROP TABLE generations");
            sql.execute("DROP TABLE origin");
            sql.execute("DROP TABLE discarded");
            sql.execute("DROP TABLE startup_patch");
            try (java.sql.PreparedStatement insert = db.prepareStatement(
                    "INSERT INTO interrupted VALUES(?,?,?,?,?,?,?)")) {
                byte[] xml = DefaultSessionFactory.contents();
                insert.setString(1, java.util.UUID.randomUUID().toString());
                insert.setString(2, "fixture");
                insert.setString(3, "default");
                insert.setString(4, "legacy");
                insert.setLong(5, 1);
                insert.setBytes(6, xml);
                insert.setBytes(7, java.security.MessageDigest.getInstance("SHA-256").digest(xml));
                insert.executeUpdate();
            }
            sql.execute("PRAGMA user_version=1");
        }
        RecoveryLedger ledger = new RecoveryLedger(program);
        assert ledger.candidates().size() == 1;
        try (RecoveryOwner.Claim claim = RecoveryOwner.claimNext(program)) {
            assert claim != null && claim.image.generation.equals("legacy");
            assert decode(claim.image).get(0).name.equals("Default");
            ledger.decline(claim.image);
            claim.retired();
        }
        assert ledger.candidates().isEmpty();
    }

    /** Continuous editing cannot postpone the first deadline. Another instance saves concurrently. */
    private static void continuous(Path program, Path source, Path other) throws Exception {
        byte[] original = workload();
        Files.write(source, original);
        Files.write(other, original);
        try (SessionManager a = SessionServices.manager(program); SessionManager b = SessionServices.manager(program)) {
            a.open(source);
            b.open(other);
            SessionEditor editor = a.editor();
            long start = System.nanoTime();
            editor.commands(0).renameTab("Start");
            b.editor().commands(0).renameTab("Other instance");
            SessionEditor.Revision first = editor.revision();
            int count = 0;
            while (latest(program, first.generation) == null && System.nanoTime() - start < LIMIT) {
                Thread.sleep(100);
                editor.commands(0).renameTab("Revision " + ++count);
            }
            RecoveryLedger.Image image = await(program, first, start);
            assert image.revision > first.number;
            assert decode(image).size() == 20;
            await(program, b.editor().revision(), start);
            assert new RecoveryLedger(program).candidates().size() == 2;
            assert RecoveryOwner.claimNext(program) == null;
            SessionEditor.Revision last = editor.revision();
            b.editor().save();
            assert decode(await(program, last, start)).equals(last.tabs);
            assert new RecoveryLedger(program).candidates().size() == 1;
        }
        assert Arrays.equals(original, Files.readAllBytes(source));
        assert new RecoveryLedger(program).candidates().isEmpty();
    }

    /** Dispatch the crash child or run recovery trials against disposable program directories. */
    public static void main(String[] args) throws Exception {
        if (!RecoveryCheck.class.desiredAssertionStatus()) {
            throw new AssertionError("Run with -ea");
        }
        if (args.length != 0) {
            child(Paths.get(args[0]), Paths.get(args[1]));
            return;
        }
        Path root = Files.createTempDirectory("recovery checks ");
        Path program = Files.createDirectory(root.resolve("portable app"));
        Path source = Files.write(root.resolve("custom.xml"), DefaultSessionFactory.contents());
        Path other = root.resolve("other.xml");
        try {
            lifecycle(program, source);
            saveRace(program, source);
            retry(program, source);
            continuous(program, source, other);
            migration(program);
            for (boolean commit : new boolean[]{false, true}) {
                decision(program, source, commit, false, false);
                decision(program, source, commit, false, true);
                decision(program, source, commit, true, true);
            }
            switchDecision(program, source, other);
            orphan(program, source, other);
            System.out.println("Recovery checks passed");
        } finally {
            for (Path directory : new Path[]{program, root}) {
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
