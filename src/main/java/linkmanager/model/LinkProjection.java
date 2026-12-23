package linkmanager.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Stable display ordering, independent of manual storage order and Swing. */
public final class LinkProjection {
    private LinkProjection() {}

    /** Derives display order without changing the saved manual sequence. */
    public static List<Link> visibleLinks(Tab tab, Section section) {
        // Sort a copy so returning to manual order exposes the original sequence, including ties.
        List<Link> links = new ArrayList<>(section.links);
        Comparator<Link> name = Comparator.comparing(link -> link.name, String.CASE_INSENSITIVE_ORDER);
        if ("NAME".equals(tab.sort)) {
            links.sort(name);
        } else if ("TARGET".equals(tab.sort)) {
            links.sort(Comparator.comparing(link -> link.target.displayText(), String.CASE_INSENSITIVE_ORDER));
        } else if ("TYPE".equals(tab.sort)) {
            links.sort(Comparator.comparingInt((Link link) -> link.target.kind.ordinal()).thenComparing(name));
        }
        return links;
    }
}
