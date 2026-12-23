import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;
import javax.swing.*;
import linkmanager.model.*;
import linkmanager.storage.xml.SessionReader;
import linkmanager.application.session.SessionValidator;

/** Disposable manual lab helper. Verification never dispatches a session target. */
public final class LaunchProbe {
    /** Read both generated files through the production reader before handing them to the tester. */
    private static void verify(String file, int tabs, int sections, int links) throws IOException {
        try (InputStream input = Files.newInputStream(Paths.get(file))) {
            List<Tab> session = SessionReader.read(input);
            for (Tab tab : session) {
                for (Section section : tab.sections) {
                    sections--;
                    for (Link link : section.links) {
                        SessionValidator.validate(link);
                        links--;
                    }
                }
            }
            if (session.size() != tabs || sections != 0 || links != 0) throw new IOException("Wrong fixture counts");
        }
    }

    /** Serve only constant text on IPv4 loopback until Enter. Never serve files or log requests. */
    private static void serve() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 18747), 0);
        server.createContext("/phase7", request -> {
            byte[] page = "Phase 7 browser check passed.".getBytes(StandardCharsets.UTF_8);
            request.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
            request.getResponseHeaders().set("Cache-Control", "no-store");
            request.sendResponseHeaders(200, page.length);
            try (OutputStream output = request.getResponseBody()) { output.write(page); }
        });
        server.start();
        try {
            System.out.println("Phase 7 ready on 127.0.0.1:18747. Press Enter here to stop.");
            System.in.read();
        } finally {
            server.stop(0);
        }
    }

    /** Select fixture validation, the loopback server or the argument and working directory display. */
    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "verify":
                verify(args[1], 2, 4, 13);
                verify(args[2], 20, 100, 5000);
                break;
            case "serve":
                serve();
                break;
            case "show":
                StringBuilder display = new StringBuilder(System.getProperty("user.dir"));
                for (int i = 1; i < args.length; i++) {
                    display.append("\n").append(i).append(" [").append(args[i]).append("]");
                }
                SwingUtilities.invokeAndWait(() -> JOptionPane.showMessageDialog(null, display.toString(),
                        "Phase 7 argument viewer", JOptionPane.INFORMATION_MESSAGE));
                break;
            default:
                throw new IllegalArgumentException("Expected verify, serve or show.");
        }
    }
}
