package linkmanager.ui.swing;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.swing.*;
import linkmanager.SessionServices;
import linkmanager.application.port.ConsoleBatch;
import linkmanager.application.port.TargetLauncher;
import linkmanager.application.session.SessionManager;
import linkmanager.model.*;
import linkmanager.model.target.CommandTarget;
import linkmanager.model.target.LinkTarget;
import linkmanager.platform.windows.SessionDialogs;
import linkmanager.storage.xml.SessionWriter;

/** Exercise Test Various through Swing without opening any real target or network share. */
public final class MixedRunCheck implements TargetLauncher {
    private final List<String> calls = new CopyOnWriteArrayList<>();
    private MainWindow frame;

    @Override public Optional<CompletionStage<Void>> dispatch(LinkTarget target) throws IOException {
        calls.add(target.value);
        if ("missing.txt".equals(target.value)) throw new IOException("Controlled failure");
        return Optional.empty();
    }

    @Override public ConsoleBatch console() {
        return new ConsoleBatch() {
            public CompletionStage<Integer> submit(String name, CommandTarget command) {
                calls.add(command.value);
                return CompletableFuture.completedFuture(0);
            }
            public void close() { }
        };
    }

    private static Link link(String name, String type, String value) {
        return new Link(name, name, type, value, Collections.emptyList(), null);
    }

    private void run(int[] rows, String summary, List<String> expected) throws Exception {
        calls.clear();
        JTextArea[] messages = new JTextArea[1];
        int[] start = new int[1];
        SwingUtilities.invokeAndWait(() -> {
            JPanel bottom = (JPanel) ((JSplitPane) frame.getContentPane()).getBottomComponent();
            java.awt.BorderLayout layout = (java.awt.BorderLayout) bottom.getLayout();
            JScrollPane pane = (JScrollPane) layout.getLayoutComponent(java.awt.BorderLayout.CENTER);
            messages[0] = (JTextArea) pane.getViewport().getView();
            start[0] = messages[0].getDocument().getLength();
            JList<?> list = frame.listAt(0);
            list.setSelectedIndices(rows);
            list.getActionMap().get(list.getInputMap().get(KeyStroke.getKeyStroke("R"))).actionPerformed(null);
        });
        for (int i = 0; i < 200; i++) {
            boolean[] done = {false};
            SwingUtilities.invokeAndWait(() -> {
                if (messages[0].getText().substring(start[0]).contains(summary)) {
                    assert Arrays.equals(rows, frame.listAt(0).getSelectedIndices());
                    done[0] = true;
                }
            });
            if (done[0]) {
                assert calls.equals(expected) : calls;
                return;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Missing batch result: " + summary + " " + calls);
    }

    private void exercise() throws Exception {
        Path root = Files.createTempDirectory("mixed-run-");
        Path file = root.resolve("session.xml");
        List<Link> first = Arrays.asList(link("C", "PATH", "file.txt"),
                link("B", "PATH", "missing.txt"), link("A", "WEB", "https://example.invalid/"));
        List<Link> last = Arrays.asList(link("F", "CMD", "echo probe"),
                link("E", "PATH", "\\\\host\\share"), link("D", "PATH", "folder"));
        Tab tab = new Tab("t", "Test Various", false, "NAME", Arrays.asList(
                new Section("s1", "First", first), new Section("s2", "Last", last)));
        byte[] original = SessionWriter.encode(Collections.singletonList(tab));
        Files.write(file, original);
        try (SessionManager manager = SessionServices.manager(root)) {
            manager.open(file);
            try {
                SwingUtilities.invokeAndWait(() -> {
                    frame = new MainWindow(manager, SessionDialogs::bind, this);
                    frame.setVisible(true);
                });
                List<String> order = Arrays.asList("https://example.invalid/", "missing.txt", "file.txt",
                        "folder", "\\\\host\\share", "echo probe");
                int[] rows = {1, 2, 3, 5, 6, 7};
                for (int i = 0; i < rows.length; i++) {
                    run(new int[]{rows[i]}, i == 1 ? "0 accepted, 1 failed" : "1 accepted, 0 failed",
                            Collections.singletonList(order.get(i)));
                }
                run(rows, "5 accepted, 1 failed, 0 skipped", order);
                assert !manager.editor().hasPendingChanges() && !manager.editor().canUndo();
            } finally {
                if (frame != null) SwingUtilities.invokeAndWait(frame::dispose);
            }
        }
        assert Arrays.equals(original, Files.readAllBytes(file));
        System.out.println("Test Various individual and sorted batch dispatch passed");
    }

    public static void main(String[] args) throws Exception {
        new MixedRunCheck().exercise();
    }
}
