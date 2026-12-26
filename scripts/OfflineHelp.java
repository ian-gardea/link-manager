import java.security.Permission;
import java.util.concurrent.atomic.AtomicInteger;
import linkmanager.ui.swing.HelpCheck;

/** Java 8 test process only. Reject even DNS lookups without changing the host network. */
public final class OfflineHelp extends SecurityManager {
    private final AtomicInteger attempts = new AtomicInteger();

    @Override public void checkPermission(Permission permission) {
        if (permission instanceof java.net.SocketPermission) {
            attempts.incrementAndGet();
            throw new SecurityException("Network denied in Help trial");
        }
    }

    public static void main(String[] args) throws Exception {
        if (!OfflineHelp.class.desiredAssertionStatus()) throw new IllegalStateException("Enable assertions");
        OfflineHelp guard = new OfflineHelp();
        System.setSecurityManager(guard);
        try {
            guard.checkConnect("example.invalid", 443);
            throw new AssertionError("Network guard failed");
        } catch (SecurityException expected) {
            if (guard.attempts.getAndSet(0) != 1) throw new AssertionError(expected);
        }
        HelpCheck.main(args);
        if (System.getSecurityManager() != guard || guard.attempts.get() != 0)
            throw new AssertionError("Unexpected network access");
        System.out.println("PASS 11 topics, guide reuse, About and GPL. Java socket requests: 0");
    }
}
