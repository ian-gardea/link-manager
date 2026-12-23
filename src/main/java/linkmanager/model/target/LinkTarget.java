package linkmanager.model.target;

import java.util.List;
import java.util.Objects;

/** Literal persisted payload. Kind order defines the stable type sort used by the editor. */
public abstract class LinkTarget {
    /** Dispatch categories distinguish shell resources, web addresses, executables and explicit command text. */
    public enum Kind { PATH, WEB, APP, CMD }

    /** Suggest a kind for new input only. Shell commands require explicit selection. */
    public static Kind infer(String value) {
        String lower = WebTarget.address(value).toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("https://") || lower.startsWith("http://")) return Kind.WEB;
        return lower.endsWith(".exe") ? Kind.APP : Kind.PATH;
    }

    /** Exact Target column text shared by sorting, tooltips and editing. */
    public String displayText() {
        return value;
    }

    public final Kind kind;
    public final String value;

    /** Retain the original target text for editing and persistence. */
    LinkTarget(Kind kind, String value) {
        this.kind = kind;
        this.value = Objects.requireNonNull(value);
    }

    /** Map XML and dialog fields without probing a resource or rewriting legacy text. */
    public static LinkTarget of(String type, String value, List<String> arguments, String directory) {
        if ("APP".equals(type)) return new ApplicationTarget(value, arguments, directory);
        if (!arguments.isEmpty() || directory != null) {
            throw new IllegalArgumentException("Only applications have arguments and a working directory.");
        }
        switch (type) {
            case "PATH": return new PathTarget(value);
            case "WEB": return new WebTarget(value);
            case "CMD": return new CommandTarget(value);
            default: throw new IllegalArgumentException("Unknown target type.");
        }
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof LinkTarget)) return false;
        LinkTarget target = (LinkTarget) other;
        return kind == target.kind && value.equals(target.value);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, value);
    }
}
