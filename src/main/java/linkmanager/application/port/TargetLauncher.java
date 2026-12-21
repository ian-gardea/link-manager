package linkmanager.application.port;

import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import linkmanager.model.target.LinkTarget;

/** Future worker-side dispatch. Throw on failure, return empty when accepted without a waitable activity. */
@FunctionalInterface
public interface TargetLauncher {
    Optional<CompletionStage<Void>> dispatch(LinkTarget target) throws IOException;
}
