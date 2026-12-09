package linkmanager.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** An immutable section holding links in their saved order. */
public final class Section {
    /** The section's saved identifier. */
    public final String id;
    /** The section's saved name. */
    public final String name;
    /** Links belonging to this section. */
    public final List<Link> links;

    /** Creates a section and snapshots its link order. */
    public Section(String id, String name, List<Link> links) {
        this.id = id;
        this.name = name;
        this.links = Collections.unmodifiableList(new ArrayList<>(links));
    }
}
