package linkmanager.platform.windows;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Interactive desktop smoke test. Only address unique windows created by this test process. */
public final class DialogCheck {
    private interface User extends StdCallLibrary {
        interface Visitor extends StdCallCallback {
            boolean visit(Pointer window, Pointer data);
        }
        boolean EnumWindows(Visitor visitor, Pointer data);
        boolean EnumChildWindows(Pointer window, Visitor visitor, Pointer data);
        int GetClassNameW(Pointer window, char[] text, int length);
        int GetWindowTextW(Pointer window, char[] text, int length);
        boolean IsWindowVisible(Pointer window);
        Pointer SendMessageW(Pointer window, int message, Pointer control, WString text);
        Pointer FindWindowW(WString type, WString title);
        int GetWindowThreadProcessId(Pointer window, IntByReference pid);
        boolean PostMessageW(Pointer window, int message, Pointer command, Pointer data);
    }

    private interface Kernel extends StdCallLibrary {
        int GetCurrentProcessId();
    }

    /** Script selection or cancellation and compare it with the picker result. */
    private static void choose(Path path, boolean save, boolean cancel) throws Exception {
        System.out.println("Testing " + path + " save=" + save + " cancel=" + cancel);
        String title = "Link Manager picker test " + UUID.randomUUID();
        drive(title, path, cancel, () -> {
            Path result = SessionDialogs.choose(save, title);
            if (cancel ? result != null : !path.equals(result)) {
                throw new AssertionError("Unexpected picker result " + result);
            }
        });
    }

    interface Interaction {
        void run() throws Exception;
    }

    /** Drive only the native picker in this test JVM, including when owned by a Swing frame. */
    static void drive(String title, Path path, boolean cancel, Interaction interaction) throws Exception {
        drive(title, path, cancel, interaction, "Edit");
    }

    private static void drive(String title, Path path, boolean cancel, Interaction interaction, String inputClass)
            throws Exception {
        User user = Native.load("user32", User.class);
        int self = Native.load("kernel32", Kernel.class).GetCurrentProcessId();
        AtomicBoolean finished = new AtomicBoolean();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread drive = new Thread(() -> {
            long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(9);
            boolean sent = false;
            while (!finished.get() && System.nanoTime() < limit) {
                Pointer window = user.FindWindowW(new WString("#32770"), new WString(title));
                IntByReference pid = new IntByReference();
                if (!sent && window != null && user.IsWindowVisible(window)
                        && user.GetWindowThreadProcessId(window, pid) != 0
                        && pid.getValue() == self) {
                    try {
                        Thread.sleep(650);
                    } catch (InterruptedException end) {
                        return;
                    }
                    if (!cancel) {
                        AtomicBoolean populated = new AtomicBoolean();
                        user.EnumChildWindows(window, (control, unused) -> {
                            char[] type = new char[64];
                            user.GetClassNameW(control, type, type.length);
                            if (user.IsWindowVisible(control) && inputClass.equals(Native.toString(type))) {
                                user.SendMessageW(control, 12, null, new WString(path.toString()));
                                populated.set(true);
                                return false;
                            }
                            return true;
                        }, null);
                        if (!populated.get()) {
                            throw new AssertionError("No filename input");
                        }
                    }
                    sent = user.PostMessageW(window, 0x111, Pointer.createConstant(cancel ? 2 : 1), null);
                    System.out.println("Posted command: " + sent);
                }
                try {
                    Thread.sleep(150);
                } catch (InterruptedException end) {
                    return;
                }
            }
        });
        drive.setUncaughtExceptionHandler((thread, error) -> failure.compareAndSet(null, error));
        // A failed or hung driver cannot be responsible for dismissing its own modal picker.
        Thread watchdog = new Thread(() -> {
            long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(9);
            while (!finished.get()) {
                if (System.nanoTime() >= limit) {
                    failure.compareAndSet(null, new AssertionError("Timed out waiting for the native picker"));
                }
                if (failure.get() != null) {
                    Pointer picker = user.FindWindowW(new WString("#32770"), new WString(title));
                    IntByReference pid = new IntByReference();
                    if (picker != null && user.GetWindowThreadProcessId(picker, pid) != 0 && pid.getValue() == self) {
                        user.PostMessageW(picker, 0x111, Pointer.createConstant(2), null);
                    }
                }
                if (System.nanoTime() >= limit + TimeUnit.SECONDS.toNanos(3)) {
                    failure.get().printStackTrace();
                    Runtime.getRuntime().halt(2);
                }
                try {
                    Thread.sleep(100);
                } catch (InterruptedException done) {
                    return;
                }
            }
        });
        watchdog.setDaemon(true);
        watchdog.start();
        drive.setDaemon(true);
        drive.start();
        try {
            interaction.run();
        } finally {
            finished.set(true);
            watchdog.interrupt();
            drive.join(1000);
            if (failure.get() != null) throw new AssertionError("Picker driver failed", failure.get());
        }
    }

    /** Exercise open and save dialogs on the interactive desktop with disposable paths. */
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("picker test ");
        Path existing = Files.write(root.resolve("existing \u2603.xml"), new byte[]{42});
        Path fresh = root.resolve("new \u2603.xml");
        try {
            String title = "Missing input " + UUID.randomUUID();
            try {
                drive(title, fresh, false, () -> {
                    if (SessionDialogs.choose(true, title) != null) throw new AssertionError("Expected cancel");
                }, "MissingEdit");
                throw new AssertionError("Driver failure was lost");
            } catch (AssertionError expected) {
                if (expected.getCause() == null || !"No filename input".equals(expected.getCause().getMessage())) {
                    throw expected;
                }
            }
            choose(existing, false, false);
            choose(fresh, true, false);
            if (Files.exists(fresh)) {
                throw new AssertionError("Picker created destination");
            }
            try (SessionFileLock held = new SessionFileLock(existing, false)) {
                choose(existing, true, false);
                choose(existing, true, true);
            }
            if (Files.readAllBytes(existing)[0] != 42) {
                throw new AssertionError("Picker touched source");
            }
            System.out.println("Passed native Open, Save As, locked destination and cancellation");
        } finally {
            Files.deleteIfExists(existing);
            Files.deleteIfExists(fresh);
            Files.delete(root);
        }
    }
}
