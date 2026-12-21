package linkmanager.ui.swing;

import javax.swing.DefaultListModel;
import linkmanager.application.session.SessionEditCommands;
import linkmanager.model.Tab;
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

    /** Manual insertion anchor for this projected row. */
    Object item() {
        return link == null ? section : link;
    }

    String id() {
        return link == null ? section.id : link.id;
    }

    /** Builds the visible rows from one immutable tab without changing its manual order. */
    static DefaultListModel<SessionRow> rows(Tab tab) {
        DefaultListModel<SessionRow> rows = new DefaultListModel<>();
        for (Section section : tab.sections) {
            rows.addElement(new SessionRow(section, null));
            for (Link link : SessionEditCommands.visibleLinks(tab, section)) {
                rows.addElement(new SessionRow(section, link));
            }
        }
        return rows;
    }
}
