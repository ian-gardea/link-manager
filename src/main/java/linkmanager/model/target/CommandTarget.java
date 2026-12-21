package linkmanager.model.target;

/** Command text preserved verbatim for round trips. */
public final class CommandTarget extends LinkTarget {
    public CommandTarget(String value) {
        super(Kind.CMD, value);
    }
}
