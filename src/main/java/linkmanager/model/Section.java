package linkmanager.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** An immutable section holding links in their saved order. */
public final class Section {
    /** The section's saved identifier. */
    public final String id;
    /** The section's saved name. */
    public final String name;
    /** Manual link order, preserved even when the tab displays a sorted projection. */
    public final List<Link> links;

    /** Creates a section and snapshots its link order. */
    public Section(String id, String name, List<Link> links) {
        this.id = id;
        this.name = name;
        this.links = Collections.unmodifiableList(new ArrayList<>(links));
    }

    /** Copy with a new saved order. */
    public Section withLinks(List<Link> links) {
        return new Section(id, name, links);
    }

    /** Compares all persisted fields so reverting an edit clears pending changes. */
    @Override
    public boolean equals(Object value) {
        if (this == value) {
            return true;
        }
        if (!(value instanceof Section)) {
            return false;
        }
        Section other = (Section) value;
        return Objects.equals(id, other.id)
                && Objects.equals(name, other.name)
                && Objects.equals(links, other.links);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, name, links);
    }
}
