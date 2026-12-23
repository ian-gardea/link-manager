package linkmanager.model.target;

/** File or folder path preserved verbatim for round trips. */
public final class PathTarget extends LinkTarget {
    /** Keep the supplied path unresolved until launch so offline resources remain editable. */
    public PathTarget(String value) {
        super(Kind.PATH, value);
    }
}
