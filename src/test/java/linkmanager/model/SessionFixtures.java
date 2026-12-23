package linkmanager.model;

import java.util.*;

/** Synthetic tab sets for headless and Swing checks. */
public final class SessionFixtures {
    private SessionFixtures() {}

    /** Create a synthetic entry with caller-controlled identity and display name. */
    public static Link link(String id, String name) {
        return new Link(id, name, "PATH", "relative path & snow ☃", Collections.emptyList(), null);
    }

    /** Build repeatable tab content for ordering and scale checks without reading user files. */
    public static List<Tab> fixture(int count, int size) {
        List<Tab> tabs = new ArrayList<>();
        for (int t = 0; t < count; t++) {
            List<Section> sections = new ArrayList<>();
            for (int s = 0; s < 5; s++) {
                List<Link> links = new ArrayList<>();
                String key = "s" + t + "-" + s;
                for (int i = 0; i < size; i++) links.add(link(key + "-" + i, "Item " + (size - i)));
                sections.add(new Section(key, "Duplicate", links));
            }
            tabs.add(new Tab("t" + t, "Tab " + t, true, "CUSTOM", sections));
        }
        return tabs;
    }
}
