package linkmanager.ui.swing;

import linkmanager.model.Link;
import linkmanager.model.Section;

/** Identifies a section header or a link together with its containing section. */
final class SessionRow {
    final Section section;
    final Link link;

    /** Creates a row for the given section. A null link represents the section header. */
    SessionRow(Section section, Link link) {
        this.section = section;
        this.link = link;
    }
}
