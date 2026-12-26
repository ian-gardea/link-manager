import java.nio.file.*;
import javax.swing.SwingUtilities;
import main.java.com.linkmanager.app.ui.*;

/** Generate disposable XML using the original 1.0 writer without starting the legacy application. */
public final class LegacyFixtures {
    private static void add(CustomTabList tabs, String name, String target) {
        tabs.getTabList().get(tabs.getTabCount() - 1).getLinkList()
                .addElement(name, target, CustomLink.determineType(target));
    }

    public static void main(String[] args) throws Exception {
        Path out = Files.createDirectory(Paths.get(args[0]));
        SwingUtilities.invokeAndWait(() -> {
            CustomTabList tabs = new CustomTabList();
            tabs.saveDocument(out.resolve("blank.xml").toFile());
            tabs.setTitleAt(0, "Startup");
            add(tabs, "Zulu", "COMMAND: echo LM_FIRST");
            add(tabs, "____", "SEPARATOR");
            add(tabs, "Alpha", "COMMAND: echo LM_SECOND");
            add(tabs, "Final", "SEPARATOR");
            add(tabs, "Middle", "COMMAND: echo LM_THIRD");
            tabs.addTab("No separators");
            add(tabs, "Café & 雪", "https://example.invalid/?a=1&b=2");
            tabs.saveDocument(out.resolve("startup.xml").toFile());

            tabs = new CustomTabList();
            tabs.setTitleAt(0, "Mixed");
            add(tabs, "Before", "C:\\before.txt");
            add(tabs, "One", "C:\\CUSTOM_VAR\\one.txt");
            add(tabs, "After", "https://example.invalid/");
            tabs.addTab("All skipped");
            add(tabs, "Two", "https://example.invalid/CUSTOM_VAR");
            add(tabs, "Three", "COMMAND: echo CUSTOM_VAR");
            tabs.saveDocument(out.resolve("skips.xml").toFile());

            tabs = new CustomTabList();
            add(tabs, "Bare website", "www.example.org");
            tabs.saveDocument(out.resolve("www.xml").toFile());
            for (String[] sample : new String[][]{
                    {"relative", "documents\\report.txt"}, {"shortcut", "C:\\links\\site.url"},
                    {"windows", "%windir%\\System32"}}) {
                tabs = new CustomTabList();
                add(tabs, sample[0], sample[1]);
                tabs.saveDocument(out.resolve(sample[0] + ".xml").toFile());
            }
        });
    }
}
