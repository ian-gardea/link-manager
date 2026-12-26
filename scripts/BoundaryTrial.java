import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import linkmanager.SessionServices;
import linkmanager.application.launch.*;
import linkmanager.application.port.WindowLayout;
import linkmanager.application.session.*;
import linkmanager.model.*;
import linkmanager.storage.settings.StartupSettings;
import linkmanager.storage.xml.SessionWriter;

/** Windows release probes using only generated sessions and a disposable read-only INI. */
public final class BoundaryTrial {
    public static void main(String[] args) throws Exception {
        if (!BoundaryTrial.class.desiredAssertionStatus()) throw new IllegalStateException("Enable assertions");
        AtomicInteger calls = new AtomicInteger();
        try (BatchLauncher launcher = new BatchLauncher(target -> {
            calls.incrementAndGet();
            return Optional.empty();
        }, message -> calls.incrementAndGet(), Runnable::run)) {
            launcher.activate("test");
            launcher.run(Collections.emptyList());
        }
        assert calls.get() == 0;
        System.out.println("Empty batch produced no progress or dispatch");
        BatchLauncherCheck.main(args);
        Path root = Files.createTempDirectory("LM14H-boundary");
        List<Tab> tabs = SessionFixtures.fixture(1, 1);
        Path file = Files.write(root.resolve("session.xml"), SessionWriter.encode(tabs));
        StartupSettings.installDefaults(root);
        try (SessionManager manager = SessionServices.manager(root)) {
            manager.open(file);
            SessionEditor editor = manager.editor();
            assert editor.commands(0).deleteTab();
            assert editor.tabs().size() == 1 && editor.tabs().get(0).name.equals("Default");
            editor.undo();
            assert editor.tabs().equals(tabs) && !editor.hasPendingChanges();
        }
        System.out.println("Last tab replaced and Undo restored original");
        Path ini = root.resolve("link-manager.ini");
        byte[] prior = Files.readAllBytes(ini);
        WindowLayout before = StartupSettings.layout(root);
        WindowLayout after = before.withColumns(!before.showType, before.showTarget, 245, 90);
        Files.setAttribute(ini, "dos:readonly", true);
        try {
            StartupSettings.saveLayout(root, before, after);
            throw new AssertionError("Read-only INI replaced");
        } catch (IOException denied) {
            System.out.println("Denied INI write " + denied.getClass().getSimpleName());
            assert Arrays.equals(prior, Files.readAllBytes(ini));
            try (DirectoryStream<Path> staged = Files.newDirectoryStream(root, "settings-*.tmp")) {
                assert !staged.iterator().hasNext();
            }
        } finally {
            Files.setAttribute(ini, "dos:readonly", false);
        }
        StartupSettings.saveLayout(root, before, after);
        assert StartupSettings.layout(root).showType == after.showType;
        System.out.println("Original settings preserved, retry persisted");
    }
}
