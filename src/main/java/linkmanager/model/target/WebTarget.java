package linkmanager.model.target;

/** Web address preserved verbatim for round trips. */
public final class WebTarget extends LinkTarget {
    public WebTarget(String value) {
        super(Kind.WEB, value);
    }
}
