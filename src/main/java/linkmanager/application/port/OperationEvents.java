package linkmanager.application.port;

/** Receives an operation message on the publishing thread. UI sinks must dispatch to the EDT. */
@FunctionalInterface
public interface OperationEvents {
    /** Deliver a user-facing status message to the registered consumer. */
    void publish(String message);
}
