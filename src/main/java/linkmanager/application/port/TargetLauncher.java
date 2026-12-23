package linkmanager.application.port;

import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import linkmanager.model.target.LinkTarget;

/** Worker-side dispatch. Throw on failure, return empty when accepted without a waitable activity. */
@FunctionalInterface
public interface TargetLauncher extends AutoCloseable {
    /** Keep the native error number separate from any display text or target data. */
    final class NativeFailure extends IOException {
        private static final long serialVersionUID = 1334016284413844383L;

        public final int code;

        /** Preserve the platform error code alongside a message suitable for display. */
        public NativeFailure(int code, String message) {
            super(message);
            this.code = code;
        }
    }

    /** Open one submission channel per batch. Use display-safe IOException messages. */
    default ConsoleBatch console() throws IOException { throw new IOException("Console unavailable."); }
    /** Release adapter resources without requiring every implementation to own a worker. */
    @Override default void close() { }
    /** Return a reliable exit signal if available. Failure text must be safe for display. */
    Optional<CompletionStage<Void>> dispatch(LinkTarget target) throws IOException;
}
