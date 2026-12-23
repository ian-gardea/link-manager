package linkmanager.model.target;

/** Web address preserved verbatim for round trips. */
public final class WebTarget extends LinkTarget {
    // A relative filename can also contain dots. Only infer recognizable host forms.
    private static final java.util.regex.Pattern HOST = java.util.regex.Pattern.compile(
            "(?i)^(?:www\\.[\\w-]+(?:\\.[\\w-]+)+|(?:[\\w-]+\\.)+(?:com|org|net|edu|gov|io|co\\.uk))"
            + "(?::\\d+)?(?:[/?#]|$)");

    /** Resolve browser-style input without rewriting its display or persisted value. */
    public static String address(String value) {
        String text = value.trim();
        return HOST.matcher(text).find() ? "https://" + text : text;
    }

    /** Retain browser-style input and defer scheme expansion to address resolution. */
    public WebTarget(String value) {
        super(Kind.WEB, value);
    }
}
