package linkmanager.platform.windows;

import com.sun.jna.*;
import com.sun.jna.win32.StdCallLibrary;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import linkmanager.application.port.*;
import linkmanager.application.launch.WindowsCommandLine;
import linkmanager.application.session.SessionValidator;
import linkmanager.model.target.*;

/** Unicode Windows dispatch. Owns wait handles until exit, loss of status or shutdown. */
public final class WindowsTargetLauncher implements TargetLauncher {
    interface Kernel extends StdCallLibrary {
        boolean CreateProcessW(WString exe, char[] line, Pointer process, Pointer thread, boolean inherit,
                int flags, Pointer environment, WString directory, Pointer startup, Pointer info);
        boolean CloseHandle(Pointer handle);
        int WaitForSingleObject(Pointer handle, int timeout);
        boolean GetExitCodeProcess(Pointer handle, int[] result);
        Pointer CreateFileW(WString path, int access, int share, Pointer security, int creation, int flags, Pointer template);
        boolean SetStdHandle(int slot, Pointer handle);
        boolean WriteConsoleW(Pointer handle, WString text, int length, int[] written, Pointer reserved);
        boolean FreeConsole();
        boolean AllocConsole();
    }

    interface Ole extends StdCallLibrary {
        int CoInitializeEx(Pointer reserved, int mode);
        void CoUninitialize();
    }

    interface Shell extends StdCallLibrary {
        boolean ShellExecuteExW(ShellInfo info);
    }

    /** SHELLEXECUTEINFOW, using native alignment on both pointer widths. */
    @Structure.FieldOrder({"size","mask","owner","verb","file","parameters","directory","show","instance",
            "items","className","key","hotKey","icon","process"})
    public static final class ShellInfo extends Structure {
        public int size, mask;
        public Pointer owner;
        public WString verb, file, parameters, directory;
        public int show;
        public Pointer instance, items, className, key;
        public int hotKey;
        public Pointer icon, process;
    }

    static final Kernel API = Native.load("kernel32", Kernel.class);
    /** Each tracked handle has one completion signal and must be closed when monitoring ends. */
    private final Map<Pointer, CompletableFuture<Void>> waits = new HashMap<>();
    private final ScheduledExecutorService monitor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "Windows process observer");
        t.setDaemon(true);
        return t;
    });
    private final ExecutorService consoles = new ThreadPoolExecutor(0, 8, 20, TimeUnit.SECONDS,
            new SynchronousQueue<>(), r -> {
                Thread t = new Thread(r, "Command console channel");
                t.setDaemon(true);
                return t;
            });
    private boolean closed;

    /** Poll native handles without dedicating a thread to each application. */
    public WindowsTargetLauncher() {
        monitor.scheduleWithFixedDelay(this::poll, 100, 100, TimeUnit.MILLISECONDS);
    }

    /** Probe process handles without blocking and retire completed waits under the same lock as registration. */
    private synchronized void poll() {
        Iterator<Map.Entry<Pointer, CompletableFuture<Void>>> entries = waits.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<Pointer, CompletableFuture<Void>> entry = entries.next();
            int status = API.WaitForSingleObject(entry.getKey(), 0);
            if (status == 258) continue;
            CompletableFuture<Void> signal = entry.getValue();
            API.CloseHandle(entry.getKey());
            entries.remove();
            if (status == 0) signal.complete(null);
            else signal.completeExceptionally(new IOException("Wait failed."));
        }
    }

    /** Release monitoring resources without terminating applications launched by the user. */
    @Override public synchronized void close() {
        closed = true;
        monitor.shutdownNow();
        consoles.shutdownNow();
        waits.keySet().forEach(API::CloseHandle);
        waits.values().forEach(signal -> signal.completeExceptionally(new IOException("Observer closed.")));
        waits.clear();
    }

    /** Allocate a separate command channel for this batch. */
    @Override public ConsoleBatch console() throws IOException {
        return new WindowsConsoleBatch(consoles);
    }

    /** Expand known environment names once in filesystem fields only. */
    private static String resolve(String value) {
        java.util.regex.Matcher vars = java.util.regex.Pattern.compile("%([^%]+)%").matcher(value);
        StringBuffer result = new StringBuffer();
        while (vars.find()) {
            String replacement = System.getenv(vars.group(1));
            if (replacement != null) vars.appendReplacement(result, java.util.regex.Matcher.quoteReplacement(replacement));
        }
        return Paths.get(vars.appendTail(result).toString()).toAbsolutePath().toString();
    }

    /** Translate the numeric Windows error without exposing executable arguments. */
    private static IOException failure(int code) {
        switch (code) {
            case 2: return new TargetLauncher.NativeFailure(code, "File not found.");
            case 3: return new TargetLauncher.NativeFailure(code, "Path not found.");
            case 5: return new TargetLauncher.NativeFailure(code, "Access denied.");
            case 193: return new TargetLauncher.NativeFailure(code, "Invalid executable.");
            case 267: return new TargetLauncher.NativeFailure(code, "Invalid working directory.");
            case 1155: return new TargetLauncher.NativeFailure(code, "No application associated with this target.");
            default: return new TargetLauncher.NativeFailure(code, "Windows launch error " + code + ".");
        }
    }

    /** Caller owns the returned process handle. Close the initial thread immediately. */
    static Pointer start(String exe, String line, String directory) throws IOException {
        if (line.indexOf(0) >= 0 || line.length() >= 32767) throw new IOException("Invalid command line length or character.");
        int width = Native.POINTER_SIZE;
        // Zeroed STARTUPINFOW (only cb set), PROCESS_INFORMATION begins with two handles.
        Memory startup = new Memory(width == 8 ? 104 : 68);
        startup.clear();
        startup.setInt(0, (int) startup.size());
        Memory info = new Memory(2 * width + 8);
        if (!API.CreateProcessW(new WString(exe), Native.toCharArray(line), null, null, false, 0, null,
                directory == null ? null : new WString(directory), startup, info)) throw failure(Native.getLastError());
        API.CloseHandle(info.getPointer(width));
        return info.getPointer(0);
    }

    /**
     * Launch applications directly and delegate paths and addresses to the shell. Return a signal only for trackable processes.
     */
    @Override public Optional<CompletionStage<Void>> dispatch(LinkTarget target) throws IOException {
        Pointer handle;
        if (target instanceof ApplicationTarget) {
            ApplicationTarget app = (ApplicationTarget) target;
            String exe = resolve(app.value);
            handle = start(exe, WindowsCommandLine.format(exe, app.arguments), app.workingDirectory == null || app.workingDirectory.isEmpty()
                    ? null : resolve(app.workingDirectory));
        } else {
            if (!(target instanceof PathTarget || target instanceof WebTarget)) throw new IOException("Unsupported target.");
            if (target instanceof WebTarget) {
                try {
                    SessionValidator.validateTarget(target);
                } catch (IllegalArgumentException invalid) {
                    throw new IOException("Invalid web address.");
                }
            }
            ShellInfo info = new ShellInfo();
            info.size = info.size();
            info.mask = 0x440 | 0x100; // NOCLOSEPROCESS, FLAG_NO_UI, NOASYNC
            info.verb = new WString("open");
            String file = target instanceof PathTarget ? resolve(target.value) : WebTarget.address(target.value);
            info.file = new WString(file);
            info.show = 1;
            Ole ole = Native.load("ole32", Ole.class);
            if (ole.CoInitializeEx(null, 6) < 0) throw new IOException("Windows Shell initialization failed.");
            try {
                if (!Native.load("shell32", Shell.class).ShellExecuteExW(info)) throw failure(Native.getLastError());
            } finally {
                ole.CoUninitialize();
            }
            handle = info.process;
            if (handle == null) return Optional.empty();
            // A browser or document handler may reuse another process. Its handle cannot reliably represent this request.
            if (!(target instanceof PathTarget) || !file.toLowerCase(Locale.ROOT).endsWith(".exe")) {
                API.CloseHandle(handle);
                return Optional.empty();
            }
        }
        // Serialize registration with shutdown so a handle arriving after close is released immediately.
        synchronized (this) {
            if (closed) {
                API.CloseHandle(handle);
                return Optional.empty();
            }
            CompletableFuture<Void> signal = new CompletableFuture<>();
            waits.put(handle, signal);
            return Optional.of(signal);
        }
    }
}
