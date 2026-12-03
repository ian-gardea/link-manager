package linkmanager.storage.session;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

/** Creates the first-run session in the program directory. */
public final class DefaultSession {
    private DefaultSession() {
    }

    /**
     * Creates a XML session with one empty Default tab if the file is absent.
     * An existing regular file is left byte-for-byte intact and its contents are not validated.
     *
     * @param session destination path, including a parent directory
     * @throws IOException if the parent directory or session file cannot be created, or
     *         if the destination already exists and is not a regular file
     */
    public static void initialize(Path session) throws IOException {
        Files.createDirectories(session.getParent());
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<session version=\"2\" commitId=\"" + UUID.randomUUID() + "\">\n"
                + "  <tab id=\"" + UUID.randomUUID()
                + "\" name=\"Default\" automaticName=\"true\" sort=\"CUSTOM\"/>\n"
                + "</session>\n";
        try {
            Files.write(session, xml.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE);
        } catch (FileAlreadyExistsException alreadyExists) {
            if (!Files.isRegularFile(session)) {
                throw alreadyExists;
            }
        }
    }
}
