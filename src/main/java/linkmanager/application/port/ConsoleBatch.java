package linkmanager.application.port;

import java.io.IOException;
import java.util.concurrent.CompletionStage;
import linkmanager.model.target.CommandTarget;

/** Future ordered submission to one console. Closing ends submission, leaving accepted work running. */
public interface ConsoleBatch extends AutoCloseable {
    CompletionStage<Integer> submit(CommandTarget command) throws IOException;
    @Override void close() throws IOException;
}
