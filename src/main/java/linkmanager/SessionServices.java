package linkmanager;

import java.io.IOException;
import java.nio.file.Path;
import linkmanager.application.session.SessionManager;
import linkmanager.application.session.SessionStartup;
import linkmanager.storage.recovery.RecoveryStore;
import linkmanager.storage.session.SessionDestination;
import linkmanager.storage.settings.StartupSettings;

/** Wire all adapters to the same portable program directory. */
public final class SessionServices {
    /** Keep platform wiring behind the static factories. */
    private SessionServices() {}

    /** Start with configured selection, conversion and recovery enabled. */
    public static SessionManager start(Path program, SessionStartup.Prompts prompts) throws IOException {
        return SessionStartup.start(program.resolve("session.xml"), () -> StartupSettings.customPath(program),
                new SessionDestination(program), new RecoveryStore(program), prompts);
    }

    /** Create a controller for direct opens without running the startup selection flow. */
    public static SessionManager manager(Path program) {
        return new SessionManager(new SessionDestination(program), new RecoveryStore(program));
    }
}
