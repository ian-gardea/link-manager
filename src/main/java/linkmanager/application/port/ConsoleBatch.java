package linkmanager.application.port;

import java.io.IOException;
import java.util.concurrent.CompletionStage;
import linkmanager.model.target.CommandTarget;

/** Ordered submission to one console. Closing ends submission, leaving accepted work running. */
public interface ConsoleBatch extends AutoCloseable {
    /** Queue one command and return its eventual exit code. Submission can fail before a result exists. */
    CompletionStage<Integer> submit(String name, CommandTarget command) throws IOException;
    /** Signal the end of submissions for this batch. */
    @Override void close();
}
