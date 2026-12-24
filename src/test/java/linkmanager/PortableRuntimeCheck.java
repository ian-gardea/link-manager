package linkmanager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Verify that portable startup requires the runtime belonging to this extraction. */
public final class PortableRuntimeCheck {
    public static void main(String[] args) throws IOException {
        Path root = Files.createTempDirectory("Link Manager portable ");
        Path runtime = root.resolve("runtime");
        try {
            reject(root, root);
            Files.createDirectory(runtime);
            reject(root, root);
            LinkManagerApp.verifyPortableRuntime(root, runtime.resolve("."));
        } finally {
            Files.deleteIfExists(runtime);
            Files.delete(root);
        }
    }

    private static void reject(Path root, Path wrongHome) throws IOException {
        try {
            LinkManagerApp.verifyPortableRuntime(root, wrongHome);
            throw new AssertionError("Accepted a foreign runtime");
        } catch (IOException expected) {
            assert expected.getMessage().contains("bundled Java");
        }
    }
}
