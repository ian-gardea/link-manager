package linkmanager.model.target;

import java.util.List;
import java.util.Objects;

/** Literal persisted payload. Kind order defines the stable type sort used by the editor. */
public abstract class LinkTarget {
    public enum Kind { PATH, WEB, APP, CMD }

    public final Kind kind;
    public final String value;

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
