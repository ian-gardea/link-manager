package linkmanager.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** An immutable session tab with its saved sections in file order. */
public final class Tab {
    /** The tab's saved identifier. */
    public final String id;
    /** The name displayed on the tab. */
    public final String name;
    /** Whether the tab name was generated automatically. */
    public final boolean automaticName;
    /** Display order within each section. CUSTOM uses the stored sequence directly. */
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

    /** An explicit name disables automatic naming. */
    public Tab withName(String name) {
        return new Tab(id, name, false, sort, sections);
    }

    /** Copy with a new sort mode. */
    public Tab withSort(String sort) {
        return new Tab(id, name, automaticName, sort, sections);
    }

    /** Copy with a new saved order. */
    public Tab withSections(List<Section> sections) {
        return new Tab(id, name, automaticName, sort, sections);
    }

    /** Compares all persisted fields so reverting an edit clears pending changes. */
    @Override
    public boolean equals(Object value) {
        if (this == value) {
            return true;
        }
        if (!(value instanceof Tab)) {
            return false;
        }
        Tab other = (Tab) value;
        return Objects.equals(id, other.id)
                && Objects.equals(name, other.name)
                && automaticName == other.automaticName
                && Objects.equals(sort, other.sort)
                && Objects.equals(sections, other.sections);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, name, automaticName, sort, sections);
    }
}
