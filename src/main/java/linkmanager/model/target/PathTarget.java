package linkmanager.model.target;

/** File or folder path preserved verbatim for round trips. */
public final class PathTarget extends LinkTarget {
    public PathTarget(String value) {
        super(Kind.PATH, value);
    }
}
