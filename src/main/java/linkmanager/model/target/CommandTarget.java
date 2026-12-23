package linkmanager.model.target;

/** Command text preserved verbatim for round trips. */
public final class CommandTarget extends LinkTarget {
    /** Preserve explicit command text for the console worker, including shell metacharacters. */
    public CommandTarget(String value) {
        super(Kind.CMD, value);
    }
}
