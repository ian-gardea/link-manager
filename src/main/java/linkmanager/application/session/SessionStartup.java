package linkmanager.application.session;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import linkmanager.storage.session.DefaultSession;
import linkmanager.storage.settings.StartupSettings;

/** Ensures the selected startup path has a session file to read. */
public final class SessionStartup {
    private SessionStartup() {
    }

    /**
     * Resolves the selected path and initializes it with a default session if missing.
     *
     * @param programDirectory directory containing the local session and settings
     * @return the path of the existing or newly created session file
     * @throws IOException if settings cannot be read or the selected file cannot be accessed or created
     */
    public static Path prepare(Path programDirectory) throws IOException {
        Path session = StartupSettings.read(programDirectory);
        try {
            if (!Files.readAttributes(session, BasicFileAttributes.class).isRegularFile()) {
                throw new IOException("Expected a session file at " + session);
            }
        } catch (NoSuchFileException missing) {
            DefaultSession.initialize(session);
        }
        return session;
    }
}
