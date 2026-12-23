package linkmanager.model;

import java.util.List;
import java.util.Objects;
import linkmanager.model.target.LinkTarget;

/** An immutable saved link with its identity and target fields. */
public final class Link {
    /** The link's saved identifier. */
    public final String id;
    /** Stable across edits, including anonymous entries. Excluded from XML and equality. */
    public final String entryKey;
    /** The link's display name. */
    public final String name;
    public final LinkTarget target;

    /** Creates a link and snapshots its argument list. */
    public Link(String id, String name, String targetType, String target,
            List<String> arguments, String workingDirectory) {
        this(id, name, LinkTarget.of(targetType, target, arguments, workingDirectory));
    }

    /** Bind an immutable target to the persisted identity and display name. */
    public Link(String id, String name, LinkTarget target) {
        this(id, name, target, id == null || id.isEmpty() ? "anonymous:" + java.util.UUID.randomUUID() : "id:" + id);
    }

    /** Preserve identity when changing an immutable entry. */
    public Link revised(String name, LinkTarget target) {
        return new Link(id, name, target, entryKey);
    }

    /** Preserve the runtime entry key across edits so active launches still refer to the same entry. */
    private Link(String id, String name, LinkTarget target, String entryKey) {
        this.entryKey = entryKey;
        this.id = id;
        this.name = name;
        this.target = Objects.requireNonNull(target);
    }

    /** Compares all persisted fields so reverting an edit clears pending changes. */
    @Override
    public boolean equals(Object value) {
        if (this == value) {
            return true;
        }
        if (!(value instanceof Link)) {
            return false;
        }
        Link other = (Link) value;
        return Objects.equals(id, other.id)
                && Objects.equals(name, other.name)
                && target.equals(other.target);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, name, target);
    }
}
