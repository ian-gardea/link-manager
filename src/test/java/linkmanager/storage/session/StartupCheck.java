package linkmanager.storage.session;

import com.sun.jna.Native;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import linkmanager.SessionServices;
import linkmanager.application.session.SessionManager;
import linkmanager.application.session.SessionStartup;
import linkmanager.model.Tab;
import linkmanager.model.Link;
import linkmanager.model.Section;
import linkmanager.platform.windows.SessionDialogs;
import linkmanager.platform.windows.SessionFileLock;
import linkmanager.storage.ledger.RecoveryLedger;
import linkmanager.storage.recovery.RecoveryOwner;
import linkmanager.storage.recovery.RecoveryStore;
import linkmanager.storage.settings.StartupSettings;
import linkmanager.storage.xml.SessionReader;
import linkmanager.storage.xml.SessionWriter;

/** Scripted startup choices with real Windows handle contention and process interruption. */
public final class StartupCheck {
    private static final int RECOVER = SessionStartup.Prompts.RECOVER;
    private static final int DECLINE = SessionStartup.Prompts.DECLINE;
    private static final int CANCEL = SessionStartup.Prompts.CANCEL;
    static final Path CANCEL_PICKER = Paths.get("cancel");
    private static final int HALT = 74;

    static class Script implements SessionStartup.Prompts {
        final Queue<Integer> responses = new ArrayDeque<>();
        final Queue<Path> choices = new ArrayDeque<>();
        final Queue<Boolean> replacements = new ArrayDeque<>();
        int errors, offers, skipped;
        int missing = CANCEL;
        boolean convert;
        String problem;

        public int missingDefault(Path path) {
            return missing;
        }

        public boolean openExisting(String error) {
            problem = error;
            return !choices.isEmpty();
        }

        public Path choose() {
            Path path = choices.remove();
            return path == CANCEL_PICKER ? null : path;
        }

        public int recovery(String source, long published) {
            offers++;
            assert !source.isEmpty();
            return responses.remove();
        }

        public Path saveAs(boolean conversion) {
            return choose();
        }

        public boolean overwrite(Path file) {
            try {
                Files.readAllBytes(file);
                throw new AssertionError("Replacement prompt without ownership");
            } catch (IOException locked) {
                return replacements.remove();
            }
        }

        public boolean convert(Path path) {
            return convert;
        }

        public void skipped(List<String> entries) {
            skipped++;
            assert entries.equals(Collections.singletonList("Startup — Skip"));
        }

        public void error(String reason) {
            errors++;
            problem = reason;
        }
    }

    /** A canceled fallback leaves the INI untouched. A successful one must survive restart. */
    private static void malformedStartup(Path program, Path source) throws Exception {
        Path ini = program.resolve("link-manager.ini");
        for (String invalid : Arrays.asList("Startup", "STARTUP=default")) {
            Files.write(ini, Arrays.asList("; keep", "[session]", "startup=default", invalid,
                    "extra=keep", "[other]", "startup=keep"), StandardCharsets.UTF_8);
            byte[] original = Files.readAllBytes(ini);
            Script canceled = new Script();
            canceled.choices.add(CANCEL_PICKER);
            run(program, canceled, null, null);
            assert Arrays.equals(original, Files.readAllBytes(ini));
            Script replacement = new Script();
            replacement.choices.add(source);
            run(program, replacement, source, "Replacement");
            assert Files.readAllLines(ini).containsAll(Arrays.asList("; keep", "extra=keep",
                    "startup=keep", "; Repaired: " + invalid, "startup=" + source));
            run(program, new Script(), source, "Replacement");
        }
    }

    /** Encode a named session so the selected image can be recognized after restart. */
    private static byte[] xml(String name) throws IOException {
        return SessionWriter.encode(Collections.singletonList(new Tab(UUID.randomUUID().toString(), name,
                false, "CUSTOM", Collections.emptyList())));
    }

    /** Create an independent orphan by halting its JVM with the lease held. */
    private static void child(Path program, Path source, String mode, Path target) throws Exception {
        if ("pending".equals(mode)) {
            try (SessionManager manager = SessionServices.manager(program)) {
                manager.open(source);
                RecoveryLedger ledger = new RecoveryLedger(program);
                long start = System.nanoTime();
                manager.editor().commands(0).renameTab("Pending");
                while (System.nanoTime() - start < TimeUnit.SECONDS.toNanos(10)) {
                    for (RecoveryLedger.Candidate candidate : ledger.candidates()) {
                        RecoveryLedger.Image image = ledger.read(candidate);
                        if (image != null && image.generation.equals(manager.editor().revision().generation)
                                && manager.editor().tabs().equals(SessionReader.read(new ByteArrayInputStream(image.xml)))) {
                            long elapsed = System.nanoTime() - start;
                            assert elapsed <= TimeUnit.SECONDS.toNanos(10);
                            System.out.println("Verified populated capture in " + TimeUnit.NANOSECONDS.toMillis(elapsed) + " ms");
                            Runtime.getRuntime().halt(HALT);
                        }
                    }
                    Thread.sleep(50);
                }
            }
        } else if ("orphan".equals(mode)) {
            RecoveryStore recovery = new RecoveryStore(program);
            String generation = UUID.randomUUID().toString();
            try (RecoveryOwner owner = new RecoveryOwner(program);
                    SessionStore store = new SessionStore(program, source, false)) {
                recovery.register(owner.id(), generation, source, store.identity(), store.contents(), store.initialTabs());
                recovery.publish(generation, 1, xml("Recovered"));
                Runtime.getRuntime().halt(HALT);
            }
        } else {
            try (SessionStore store = SessionStore.reserve(program, source);
                    RecoveryOwner.Claim claim = RecoveryOwner.claimNext(program)) {
                new SessionDestination(program, boundary -> {
                    if (mode.equals(boundary)) {
                        Runtime.getRuntime().halt(HALT);
                    }
                }).write(store, target, claim.image.xml, claim.image.id, path -> true);
            }
        }
        throw new AssertionError("Missed " + mode);
    }

    /** Launch a separate JVM that can halt without running ordinary session cleanup. */
    private static void halt(Path program, Path source, String mode, Path target) throws Exception {
        Process child = new ProcessBuilder(Paths.get(System.getProperty("java.home"), "bin", "java.exe").toString(),
                "-ea", "-cp", System.getProperty("java.class.path"), StartupCheck.class.getName(),
                program.toString(), encode(source), mode, encode(target)).inheritIO().start();
        try {
            assert child.waitFor(25, TimeUnit.SECONDS) && child.exitValue() == HALT;
        } finally {
            child.destroyForcibly();
        }
    }

    /** Java 8's Windows launcher can replace non-ANSI command-line arguments with question marks. */
    private static String encode(Path file) {
        return java.util.Base64.getEncoder().encodeToString(file.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static Path decode(String value) {
        return Paths.get(new String(java.util.Base64.getDecoder().decode(value), StandardCharsets.UTF_8));
    }

    /** Drive startup with scripted answers and verify the selected path and loaded content. */
    private static void run(Path program, Script script, Path expected, String name) throws Exception {
        try (SessionManager manager = SessionServices.start(program, script)) {
            if (expected == null) {
                assert manager == null;
            } else {
                if (manager == null) {
                    throw new AssertionError(script.problem);
                }
                assert manager.path().equals(expected);
                assert manager.editor().tabs().get(0).name.equals(name);
                assert !manager.editor().hasPendingChanges() && !manager.editor().canUndo();
                assert StartupSettings.read(program).equals(expected);
                try {
                    Files.readAllBytes(expected);
                    throw new AssertionError("Lost active ownership");
                } catch (java.nio.file.FileSystemException locked) {
                    assert !(locked instanceof java.nio.file.NoSuchFileException);
                }
            }
        }
        if (expected != null) {
            assert Files.readAllBytes(expected).length > 0;
        }
    }

    /** Exercise the recovery prompt workflow across retries and subsequent startups. */
    private static void workflow(Path program, Path source, Path target) throws Exception {
        byte[] original = Files.readAllBytes(source);
        Path ini = program.resolve("link-manager.ini");
        byte[] settings = Files.readAllBytes(ini);
        halt(program, source, "orphan", target);
        RecoveryLedger ledger = new RecoveryLedger(program);
        try (SessionFileLock lock = new SessionFileLock(source, false)) {
            Script busy = new Script();
            run(program, busy, null, null);
            assert busy.offers == 0 && busy.problem.contains(source.toString());
        }
        Script cancel = new Script();
        cancel.responses.add(CANCEL);
        run(program, cancel, null, null);
        assert ledger.candidates().size() == 1;
        Path busy = Files.write(target.resolveSibling("busy.xml"), xml("Busy"));
        byte[] old = xml("Replace me");
        Files.write(target, old);
        try (SessionFileLock lock = new SessionFileLock(busy, false)) {
            Script retry = new Script();
            Collections.addAll(retry.responses, RECOVER, RECOVER, RECOVER, CANCEL);
            Collections.addAll(retry.choices, CANCEL_PICKER, busy, target);
            retry.replacements.add(false);
            run(program, retry, null, null);
            assert retry.offers == 4 && retry.errors == 1;
            assert Arrays.equals(settings, Files.readAllBytes(ini));
            assert Arrays.equals(old, Files.readAllBytes(target));
            assert ledger.candidates().size() == 1;
        }
        Script accept = new Script();
        accept.responses.add(RECOVER);
        accept.choices.add(target);
        accept.replacements.add(true);
        run(program, accept, target, "Recovered");
        assert Arrays.equals(original, Files.readAllBytes(source));
        assert ledger.candidates().isEmpty();
        run(program, new Script(), target, "Recovered");
        System.out.println("Passed contention, cancel, retry, confirmed replacement and restart");
    }

    /** Compare restart outcomes after interruption for existing and newly created destinations. */
    private static void interrupted(Path program, Path source, Path target, String point, boolean existing)
            throws Exception {
        Files.write(source, xml("Original"));
        StartupSettings.remember(program, source);
        byte[] prior = existing ? xml("Original target") : null;
        if (existing) {
            Files.write(target, prior);
        } else {
            Files.deleteIfExists(target);
        }
        halt(program, source, "orphan", target);
        halt(program, source, point, target);
        Script script = new Script();
        if ("committed".equals(point)) {
            run(program, script, target, "Recovered");
            assert script.offers == 0;
        } else {
            script.responses.add(DECLINE);
            run(program, script, source, "Original");
            assert script.offers == 1;
            assert existing ? Arrays.equals(prior, Files.readAllBytes(target)) : !Files.exists(target);
            run(program, new Script(), source, "Original");
        }
        assert new RecoveryLedger(program).candidates().isEmpty();
        System.out.println("Passed interruption " + point + " existing=" + existing);
    }

    /** Verify recovery precedes parsing and that declining leads back to the damaged-source workflow. */
    private static void invalid(Path program, Path source, Path target) throws Exception {
        StartupSettings.remember(program, source);
        halt(program, source, "orphan", target);
        Files.write(source, "<bad/>".getBytes(StandardCharsets.UTF_8));
        Files.deleteIfExists(target);
        Script accept = new Script();
        accept.responses.add(RECOVER);
        accept.choices.add(target);
        run(program, accept, target, "Recovered");
        halt(program, target, "orphan", source);
        StartupSettings.remember(program, source);
        Script decline = new Script();
        decline.responses.add(DECLINE);
        Collections.addAll(decline.choices, CANCEL_PICKER, source, target);
        run(program, decline, target, "Recovered");
        assert decline.offers == 1 && new RecoveryLedger(program).candidates().isEmpty();
        System.out.println("Passed recovery before parsing and decline to fallback");
    }

    /** Check conversion consent, skipped entries and preservation of the original legacy bytes. */
    private static void legacy(Path program, Path source, Path target) throws Exception {
        String input = "<Session><Tab ID='0' Name='Startup'>"
                + "<Link ID='0' Name='Web' Type='http' Target='https://example.org'/>"
                + "<Link ID='1' Name='____' Type='sep' Target=''/>"
                + "<Link ID='2' Name='Skip' Type='file' Target='CUSTOM_VAR'/>"
                + "<Link ID='3' Name='Command' Type='cmd' Target='COMMAND%3Aecho+%2520'/>"
                + "</Tab><Tab ID='1' Name='Empty'/></Session>";
        Files.write(source, input.getBytes(StandardCharsets.UTF_8));
        StartupSettings.remember(program, source);
        run(program, new Script(), null, null);
        Files.deleteIfExists(target);
        Script convert = new Script();
        convert.convert = true;
        Collections.addAll(convert.choices, source, target);
        run(program, convert, target, "Startup");
        assert convert.errors == 1 && convert.skipped == 1;
        assert Arrays.equals(input.getBytes(StandardCharsets.UTF_8), Files.readAllBytes(source));
        List<Tab> tabs = SessionReader.read(new ByteArrayInputStream(Files.readAllBytes(target)));
        assert tabs.size() == 2 && tabs.get(0).sections.get(0).name.equals("Default");
        assert tabs.get(0).sections.get(1).links.get(0).target.value.equals("echo %20");
        System.out.println("Passed conversion consent, source preservation, mapping and summary");
    }

    /** Exercise compatibility with an interrupted save from the earlier transaction format. */
    private static void phaseTwo(Path program, Path source, Path target) throws Exception {
        Files.write(source, xml("Original"));
        StartupSettings.remember(program, source);
        byte[] image = xml("Earlier");
        try (Connection db = DriverManager.getConnection("jdbc:sqlite:" + program.resolve("link-manager-transactions.db"));
                PreparedStatement insert = db.prepareStatement("INSERT INTO interrupted VALUES(?,?,?,?,?,?,?)")) {
            insert.setString(1, UUID.randomUUID().toString());
            insert.setString(2, "old");
            insert.setString(3, source.toString());
            insert.setString(4, "old-generation");
            insert.setInt(5, 1);
            insert.setBytes(6, image);
            insert.setBytes(7, java.security.MessageDigest.getInstance("SHA-256").digest(image));
            insert.executeUpdate();
        }
        Script script = new Script();
        script.responses.add(RECOVER);
        script.choices.add(target);
        script.replacements.add(true);
        Files.write(target, new byte[0]);
        run(program, script, target, "Earlier");
        assert Arrays.equals(image, Files.readAllBytes(target));
        run(program, new Script(), target, "Earlier");
        System.out.println("Passed Phase 2 handoff and empty destination replacement");
    }

    /** Verify which selection becomes effective after startup decisions and retries. */
    private static void selection(Path program, Path source, Path target) throws Exception {
        Path ini = program.resolve("link-manager.ini");
        Files.deleteIfExists(ini);
        Script cancel = new Script();
        run(program, cancel, null, null);
        Script create = new Script();
        create.missing = SessionStartup.Prompts.CREATE;
        run(program, create, program.resolve("session.xml"), "Default");
        assert !Files.exists(ini);
        Path moved = Files.move(program, program.resolveSibling("moved app"));
        try {
            run(moved, new Script(), moved.resolve("session.xml"), "Default");
        } finally {
            Files.move(moved, program);
        }
        Files.delete(program.resolve("session.xml"));
        Script browse = new Script();
        browse.missing = SessionStartup.Prompts.IMPORT;
        Collections.addAll(browse.choices, CANCEL_PICKER, target, source);
        run(program, browse, source, "Original");
        assert browse.errors == 1 && !Files.exists(target);
        byte[] settings = Files.readAllBytes(ini);
        halt(program, source, "orphan", target);
        Files.write(target, xml("Alternative"));
        try (SessionFileLock lock = new SessionFileLock(source, false)) {
            Script other = new Script();
            other.choices.add(target);
            run(program, other, target, "Alternative");
            assert other.offers == 0;
        }
        Files.write(ini, settings);
        Script same = new Script();
        same.responses.add(RECOVER);
        same.choices.add(source);
        same.replacements.add(true);
        run(program, same, source, "Recovered");
        assert new RecoveryLedger(program).candidates().isEmpty();
        System.out.println("Passed portable default, import, locked fallback and same-handle recovery");
    }

    /** Check independent startup decisions with separate source and destination files. */
    private static void independent(Path program, Path source, Path target) throws Exception {
        StartupSettings.remember(program, source);
        halt(program, source, "orphan", target);
        halt(program, target, "orphan", source);
        RecoveryLedger ledger = new RecoveryLedger(program);
        List<RecoveryLedger.Candidate> candidates = ledger.candidates();
        assert candidates.size() == 2;
        Script recover = new Script();
        recover.responses.add(RECOVER);
        recover.choices.add(target);
        recover.replacements.add(true);
        run(program, recover, target, "Recovered");
        assert ledger.candidates().size() == 1;
        assert ledger.candidates().get(0).id.equals(candidates.get(1).id);
        Script decline = new Script();
        decline.responses.add(DECLINE);
        run(program, decline, target, "Recovered");
        assert ledger.candidates().isEmpty();
        System.out.println("Passed exact consumption with independent orphans");
    }

    /** Save a populated session, interrupt a real capture owner, then recover to a new file. */
    private static void populated(Path program, Path source, Path target) throws Exception {
        List<Link> rows = Arrays.asList(
                new Link("p","Zulu","PATH","files\\snow \u2603.txt",Collections.emptyList(),null),
                new Link("w","Alpha","WEB","https://example.invalid/?a=1&b=2",Collections.emptyList(),null),
                new Link("a","App","APP","example.exe",Arrays.asList("", "two words"),"Work"));
        Tab first = new Tab("one","Original",false,"NAME",Arrays.asList(
                new Section("items","Group",rows), new Section("empty","Empty",Collections.emptyList())));
        Tab second = new Tab("two","Commands",false,"TYPE",Collections.singletonList(
                new Section("cmd","Commands",Collections.singletonList(
                        new Link("c","Echo","CMD","echo sample",Collections.emptyList(),null)))));
        Files.write(source, SessionWriter.encode(Arrays.asList(first, second)));
        try (SessionManager manager = SessionServices.manager(program)) {
            manager.open(source);
            manager.editor().commands(0).renameTab("Saved");
            manager.editor().save();
        }
        byte[] saved = Files.readAllBytes(source);
        assert SessionReader.read(new ByteArrayInputStream(saved)).equals(Arrays.asList(first.withName("Saved"), second));
        halt(program, source, "pending", target);
        assert Arrays.equals(saved, Files.readAllBytes(source));
        assert StartupSettings.read(program).equals(source) && Files.notExists(target);
        Script accept = new Script();
        accept.responses.add(RECOVER);
        accept.choices.add(target);
        run(program, accept, target, "Pending");
        assert accept.offers == 1 && StartupSettings.read(program).equals(target);
        assert Arrays.equals(saved, Files.readAllBytes(source));
        assert SessionReader.read(new ByteArrayInputStream(Files.readAllBytes(target)))
                .equals(Arrays.asList(first.withName("Pending"), second));
        run(program, new Script(), target, "Pending");
        assert new RecoveryLedger(program).candidates().isEmpty();
        System.out.println("Passed populated save, crash, recovery to a new file and restart");
    }

    /** Dispatch interruption children or run startup scenarios, optionally including hard-link aliases. */
    public static void main(String[] args) throws Exception {
        if (!StartupCheck.class.desiredAssertionStatus()) {
            throw new AssertionError("Run with -ea");
        }
        if (args.length == 4) {
            child(Paths.get(args[0]), decode(args[1]), args[2], decode(args[3]));
            return;
        }
        assert new SessionDialogs.Options().size() == (Native.POINTER_SIZE == 8 ? 152 : 88);
        Path root = Files.createTempDirectory("startup checks ");
        Path program = Files.createDirectory(root.resolve("portable app"));
        Path source = Files.write(root.resolve("source.xml"), xml("Original"));
        Path target = root.resolve("selected \u2603.xml");
        try {
            populated(program, root.resolve("populated.xml"), root.resolve("recovered.xml"));
            selection(program, source, target);
            independent(program, source, target);
            StartupSettings.remember(program, source);
            workflow(program, source, target);
            interrupted(program, source, target, "written", true);
            interrupted(program, source, target, "before-commit", false);
            interrupted(program, source, target, "committed", false);
            invalid(program, source, target);
            legacy(program, source, target);
            phaseTwo(program, source, target);
            if (args.length == 1 && args[0].equals("--aliases")) {
                Path alias = Files.createLink(root.resolve("alias.xml"), target);
                halt(program, target, "orphan", source);
                Script replace = new Script();
                replace.responses.add(RECOVER);
                replace.choices.add(alias);
                replace.replacements.add(true);
                run(program, replace, alias, "Recovered");
                assert Files.isSameFile(alias, target);
                run(program, new Script(), alias, "Recovered");
                System.out.println("Passed hard-link destination and alias restart");
            }
            malformedStartup(program, Files.write(root.resolve("replacement.xml"), xml("Replacement")));
        } finally {
            for (Path directory : new Path[]{program, root}) {
                try (java.nio.file.DirectoryStream<Path> files = Files.newDirectoryStream(directory)) {
                    for (Path file : files) {
                        Files.delete(file);
                    }
                }
                Files.delete(directory);
            }
        }
    }
}
