package linkmanager.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable session contents in saved order, shared across revisions and history entries. */
public final class SessionSnapshot {
    /** Ordered tab content used by history and baseline comparisons across revisions. */
    public final List<Tab> tabs;

    /** Freeze the tab sequence. Tab, section and link values are already immutable. */
    public SessionSnapshot(List<Tab> tabs) {
        List<Tab> copy = new ArrayList<>(tabs);
        if (copy.isEmpty() || copy.contains(null)) {
            throw new IllegalArgumentException("A session requires at least one valid tab.");
        }
        this.tabs = Collections.unmodifiableList(copy);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SessionSnapshot && tabs.equals(((SessionSnapshot) other).tabs);
    }

    @Override
    public int hashCode() {
        return tabs.hashCode();
    }
}
