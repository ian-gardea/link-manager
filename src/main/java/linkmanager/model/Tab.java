package linkmanager.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** An immutable session tab with its saved sections in file order. */
public final class Tab {
    /** The tab's saved identifier. */
    public final String id;
    /** The name displayed on the tab. */
    public final String name;
    /** Whether the tab name was generated automatically. */
    public final boolean automaticName;
    /** The saved sort mode. */
    public final String sort;
    /** Sections in saved order, including empty sections. */
    public final List<Section> sections;

    /** Creates a tab and snapshots its section order. */
    public Tab(String id, String name, boolean automaticName, String sort, List<Section> sections) {
        this.id = id;
        this.name = name;
        this.automaticName = automaticName;
        this.sort = sort;
        this.sections = Collections.unmodifiableList(new ArrayList<>(sections));
    }
}
