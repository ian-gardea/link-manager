package linkmanager.application.port;

import java.io.IOException;

/** Apply the same limit before allocating a native read buffer and while decoding streams. */
public final class SessionLimits {
    public static final int MAX_BYTES = 32 * 1024 * 1024;

    private SessionLimits() {}

    /** Refuse oversized sessions before a native buffer allocation or write. */
    public static void checkBytes(long size) throws IOException {
        if (size < 0 || size > MAX_BYTES) {
            throw new IOException("Session exceeds the 32 MiB limit. Choose a smaller session.");
        }
    }
}
