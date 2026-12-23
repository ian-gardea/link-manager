package linkmanager.platform.windows;

import com.sun.jna.Pointer;
import com.sun.jna.WString;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.*;
import linkmanager.application.port.ConsoleBatch;
import linkmanager.model.target.CommandTarget;
import static linkmanager.platform.windows.WindowsTargetLauncher.*;
import static linkmanager.application.launch.WindowsCommandLine.quote;

/** One pipe worker per live batch. Commands never appear in files or helper startup arguments. */
final class WindowsConsoleBatch implements ConsoleBatch {
    /** Pair command input with the future completed by the matching host reply. */
    private static final class Job {
        final String name, text;
        final CompletableFuture<Integer> result = new CompletableFuture<>();
        Job(String name, String text) { this.name = name; this.text = text; }
    }

    /** Queue this sentinel behind accepted work so the helper knows when to finish. */
    private static final Job END = new Job("", "");
    private final BlockingQueue<Job> jobs = new ArrayBlockingQueue<>(5001);
    private boolean failed;
    private final boolean pause;
    private volatile Process host;

    /** Stop only this helper, for a lost console or an interrupted submission channel. */
    void disconnect() {
        Process process = host;
        if (process != null) process.destroy();
    }

    /** Start a submission channel using the normal interactive console behavior. */
    WindowsConsoleBatch(ExecutorService workers) throws IOException {
        this(workers, true);
    }

    /** Schedule the host protocol on the supplied pool with optional final review. */
    WindowsConsoleBatch(ExecutorService workers, boolean pause) throws IOException {
        this.pause = pause;
        try {
            workers.execute(this::serve);
        } catch (RejectedExecutionException full) {
            throw new IOException("No free command console.");
        }
    }

    /** Queue one command and expose the host's exit code asynchronously. */
    @Override public synchronized CompletionStage<Integer> submit(String name, CommandTarget target) throws IOException {
        if (failed) throw new IOException("Command console closed.");
        if (jobs.remainingCapacity() <= 1) throw new IOException("Command queue full.");
        Job job = new Job(name, target.value);
        jobs.add(job);
        return job.result;
    }

    /** End submission after the jobs already queued. */
    @Override public void close() { jobs.offer(END); }

    /** Exchange one request/result at a time. EOF also covers user closure during execution. */
    private void serve() {
        Job job = null;
        try {
            host = new ProcessBuilder(Paths.get(System.getProperty("java.home"), "bin", "java.exe").toString(),
                    "-cp", System.getProperty("java.class.path"), Host.class.getName(), Boolean.toString(pause)).start();
            try (DataOutputStream out = new DataOutputStream(host.getOutputStream());
                    DataInputStream in = new DataInputStream(host.getInputStream());
                    InputStream errors = host.getErrorStream()) {
                // Wait for the host's readiness marker before sending command text.
                if (in.readInt() != 1) throw new IOException();
                while (true) {
                    if (Thread.interrupted()) throw new InterruptedException();
                    job = jobs.poll(200, TimeUnit.MILLISECONDS);
                    if (job == null) {
                        if (!host.isAlive()) throw new EOFException();
                        continue;
                    }
                    if (job == END) {
                        out.writeBoolean(false);
                        out.flush();
                        return;
                    }
                    out.writeBoolean(true);
                    write(out, job.name);
                    write(out, job.text);
                    out.flush();
                    job.result.complete(in.readInt());
                }
            }
        } catch (IOException | InterruptedException | RuntimeException error) {
            synchronized (this) {
                failed = true;
                // Complete both the active job and queued jobs so launch slots cannot remain occupied after EOF.
                if (job != null && job != END) job.result.completeExceptionally(error);
                while ((job = jobs.poll()) != null) if (job != END) job.result.completeExceptionally(error);
            }
        }
    }

    /** Prefix UTF-16 code units with their count so embedded spaces and newlines survive the pipe. */
    private static void write(DataOutputStream out, String value) throws IOException {
        out.writeInt(value.length());
        out.writeChars(value);
    }

    /** Separate JVM keeps console attachment and control events away from Swing. */
    public static final class Host {
        /** Decode one length-prefixed field using the parent JVM's character framing. */
        private static String read(DataInputStream in) throws IOException {
            int length = in.readInt();
            StringBuilder value = new StringBuilder();
            for (int i = 0; i < length; i++) value.append(in.readChar());
            return value.toString();
        }

        /** Each raw /S /C body gets its own interpreter and the same console. */
        private static int execute(String body) throws IOException {
            String cmd = Paths.get(System.getenv("SystemRoot"), "System32", "cmd.exe").toString();
            Pointer handle = start(cmd, quote(cmd) + " /d /s /c \"" + body + "\"", null);
            try {
                int[] code = new int[1];
                if (API.WaitForSingleObject(handle, -1) != 0 || !API.GetExitCodeProcess(handle, code)) {
                    throw new IOException();
                }
                return code[0];
            } finally {
                API.CloseHandle(handle);
            }
        }

        /** Prepare the helper's console independently of the parent application's standard streams. */
        private static Pointer attach(String device, int slot) throws IOException {
            Pointer handle = API.CreateFileW(new WString(device), 0xc0000000, 3, null, 3, 0, null);
            if (Pointer.nativeValue(handle) == -1) throw new IOException("Console device unavailable.");
            if (!API.SetStdHandle(slot, handle)) {
                API.CloseHandle(handle);
                throw new IOException("Console attachment failed.");
            }
            return handle;
        }

        /** Write display text to the console without mixing it with binary protocol replies. */
        private static void print(Pointer screen, String text) throws IOException {
            String line = text + "\r\n";
            if (!API.WriteConsoleW(screen, new WString(line), line.length(), new int[1], null)) throw new IOException();
        }

        /** Keep the original pipes for IPC. New console children get console standard handles. */
        public static void main(String[] args) throws IOException {
            DataInputStream in = new DataInputStream(System.in);
            DataOutputStream out = new DataOutputStream(System.out);
            API.FreeConsole();
            if (!API.AllocConsole()) throw new IOException();
            Pointer keyboard = attach("CONIN$", -10);
            Pointer screen = null;
            try {
                screen = attach("CONOUT$", -11);
                if (!API.SetStdHandle(-12, screen)) throw new IOException();
                out.writeInt(1);
                out.flush();
                while (in.readBoolean()) {
                    print(screen, "\r\n=== " + read(in).replaceAll("\\p{Cntrl}", " ") + " ===");
                    String command = read(in);
                    int code;
                    try {
                        code = execute(command);
                    } catch (IOException error) {
                        print(screen, "Command could not start or return a result.");
                        code = -1;
                    }
                    print(screen, "\r\nExit code " + code);
                    out.writeInt(code);
                    out.flush();
                }
                if (Boolean.parseBoolean(args[0])) execute("pause");
            } finally {
                if (screen != null) API.CloseHandle(screen);
                API.CloseHandle(keyboard);
            }
        }
    }
}
