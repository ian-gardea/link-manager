package linkmanager.ui.swing;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.swing.*;
import linkmanager.*;
import linkmanager.application.session.*;
import linkmanager.model.*;
import linkmanager.storage.ledger.RecoveryLedger;
import linkmanager.storage.xml.*;
import static javax.swing.SwingUtilities.invokeAndWait;

/** Run only on disposable extractions with assertions enabled. Times in ms. */
public final class PerformanceTrial {
    private static double ms(long start) { return (System.nanoTime()-start)/1e6; }

    private static void paint(MainWindow frame) {
        JComponent pane = frame.getRootPane();
        pane.paintImmediately(pane.getVisibleRect());
        java.awt.Toolkit.getDefaultToolkit().sync();
    }

    private static void cold() throws Exception {
        LinkManagerApp.main(new String[0]);
        invokeAndWait(() -> {
            for (java.awt.Frame f : java.awt.Frame.getFrames()) {
                if (f instanceof MainWindow && f.isShowing()) {
                    MainWindow window = (MainWindow) f;
                    JList<?> list = window.listAt(0);
                    assert list.isShowing() && list.isEnabled() && list.getModel().getSize()==255;
                    paint(window);
                    System.out.println("READY " + System.currentTimeMillis());
                    window.dispatchEvent(new java.awt.event.WindowEvent(window, java.awt.event.WindowEvent.WINDOW_CLOSING));
                    return;
                }
            }
            throw new AssertionError("Missing pane");
        });
    }

    private static void batch(MainWindow frame) {
        JTabbedPane tabs = (JTabbedPane)((JSplitPane)frame.getContentPane()).getTopComponent();
        long start = System.nanoTime();
        tabs.setSelectedIndex(1);
        paint(frame);
        System.out.printf(" switch=%.3f",ms(start));
        JList<?> list = frame.listAt(1);
        list.setSelectionInterval(1,5);
        JTextArea output = EditingCheck.child(frame,JTextArea.class);
        Action run = list.getActionMap().get(list.getInputMap().get(KeyStroke.getKeyStroke("R")));
        start = System.nanoTime();
        run.actionPerformed(null);
        assert output.getText().endsWith("Running 5 selected links.");
        paint(frame);
        System.out.printf(" progress=%.3f",ms(start));
    }

    private static void workload(Path root, int count) throws Exception {
        Path file = root.resolve("session.xml");
        byte[] initial = SessionWriter.encode(SessionFixtures.fixture(20,count/100));
        Files.write(file,initial);
        System.out.printf("links=%d sha256=%064x%n",count,new java.math.BigInteger(1,
                java.security.MessageDigest.getInstance("SHA-256").digest(initial)));
        if (count==50000) {
            // This shape exceeds the documented 150,000-field XML budget.
            Path prior=Files.write(root.resolve("prior.xml"),SessionWriter.encode(SessionFixtures.fixture(1,1)));
            try (SessionManager manager=SessionServices.manager(root)) {
                manager.open(prior);
                SessionEditor editor=manager.editor();
                editor.commands(0).renameTab("Keep pending");
                for (int attempt=1;attempt<=2;attempt++) {
                    long start=System.nanoTime();
                    try {
                        manager.open(file);
                        throw new AssertionError("Expected XML limit");
                    } catch (IOException limit) {
                        if (!limit.getMessage().contains("150000 XML elements and attributes")) throw limit;
                    }
                    System.out.printf("rejected=%.3f ",ms(start));
                    assert manager.editor()==editor && editor.hasPendingChanges();
                    assert editor.tabs().get(0).name.equals("Keep pending") && manager.path().equals(prior);
                    assert Arrays.equals(initial,Files.readAllBytes(file));
                }
                editor.undo();
                assert !editor.hasPendingChanges();
                System.out.println("XML limit verified");
            }
            return;
        }
        List<Tab> expected = null;
        for (int i=1;i<=(count==5000 ? 1 : 2);i++) {
            System.out.printf("pass=%d",i);
            CountDownLatch entered=new CountDownLatch(1), release=new CountDownLatch(1), completed=new CountDownLatch(5);
            MainWindow[] frame=new MainWindow[1];
            try (SessionManager manager=SessionServices.manager(root)) {
                long open=System.nanoTime();
                manager.open(file);
                SessionEditor editor=manager.editor();
                if (expected!=null) assert expected.equals(editor.tabs());
                invokeAndWait(() -> {
                    frame[0]=new MainWindow(manager,linkmanager.platform.windows.SessionDialogs::bind,target -> {
                        entered.countDown();
                        try { release.await(); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
                        completed.countDown();
                        return Optional.empty();
                    });
                    frame[0].setVisible(true);
                    paint(frame[0]);
                });
                System.out.printf(" open=%.3f",ms(open));
                try {
                    MainWindow window=frame[0];
                    invokeAndWait(() -> batch(window));
                    assert entered.await(10,TimeUnit.SECONDS);
                    invokeAndWait(() -> {
                        JTabbedPane tabs=(JTabbedPane)((JSplitPane)window.getContentPane()).getTopComponent();
                        long start=System.nanoTime();
                        tabs.setSelectedIndex(2);
                        paint(window);
                        System.out.printf(" pending=%.3f",ms(start));
                        start=System.nanoTime();
                        assert editor.commands(2).sort(editor.tabs().get(2).sort.equals("NAME")?"CUSTOM":"NAME");
                        paint(window);
                        System.out.printf(" sort=%.3f",ms(start));
                        List<Tab> before=new ArrayList<>(editor.tabs());
                        start=System.nanoTime();
                        editor.commands(2).renameTab("Temporary");
                        editor.undo();
                        paint(window);
                        assert before.equals(editor.tabs());
                        System.out.printf(" editUndo=%.3f",ms(start));
                    });
                    release.countDown();
                    assert completed.await(10,TimeUnit.SECONDS);
                    String title="Measured "+i;
                    long start=System.nanoTime();
                    invokeAndWait(() -> editor.commands(2).renameTab(title));
                    expected=new ArrayList<>(editor.tabs());
                    assert title.equals(expected.get(2).name);
                    RecoveryLedger ledger=new RecoveryLedger(root);
                    boolean found=false;
                    while (!found && ms(start)<30000) {
                        Thread.sleep(40);
                        for (RecoveryLedger.Candidate candidate : ledger.candidates()) {
                            RecoveryLedger.Image image=ledger.read(candidate);
                            if (image!=null && image.revision==editor.revision().number) {
                                assert SessionReader.read(new ByteArrayInputStream(image.xml)).equals(expected);
                                found=true;
                            }
                        }
                    }
                    assert found;
                    System.out.printf(" capture=%.3f",ms(start));
                    // Windows denies a second read handle while the editor owns this session.
                    java.lang.reflect.Field field=SessionManager.class.getDeclaredField("active");
                    field.setAccessible(true);
                    linkmanager.application.port.SessionStorage.Session owned =
                            (linkmanager.application.port.SessionStorage.Session)field.get(manager);
                    assert Arrays.equals(initial,owned.contents());
                    assert manager.path().equals(file);
                    assert linkmanager.storage.settings.StartupSettings.read(root).equals(file);
                    System.out.printf(" save=%.3f",EditingCheck.confirmedSaveMs(window));
                    assert !editor.hasPendingChanges();
                } finally {
                    release.countDown();
                    invokeAndWait(() -> frame[0].dispose());
                }
            }
            initial=Files.readAllBytes(file);
            assert SessionReader.read(new ByteArrayInputStream(initial)).equals(expected);
            Runtime rt=Runtime.getRuntime();
            System.out.printf(" heapMiB=%d verified%n",(rt.totalMemory()-rt.freeMemory())/1048576);
        }
    }

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        if (!PerformanceTrial.class.desiredAssertionStatus()) throw new IllegalStateException("Enable assertions");
        if (args[0].equals("cold")) cold();
        else if (args[0].equals("seed")) Files.write(Paths.get("session.xml"),SessionWriter.encode(SessionFixtures.fixture(20,50)));
        else workload(Files.createTempDirectory("LM14H"),Integer.parseInt(args[0]));
    }
}
