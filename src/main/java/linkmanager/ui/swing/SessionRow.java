package linkmanager.ui.swing;

import javax.swing.DefaultListModel;
import linkmanager.application.launch.WindowsCommandLine;
import linkmanager.model.target.ApplicationTarget;
import linkmanager.model.Link;
import linkmanager.model.LinkProjection;
import linkmanager.model.Section;
import linkmanager.model.Tab;

/** Identifies a section header or a link together with its containing section. */
final class SessionRow {
    final Section section;
    final Link link;
    final String targetText;

    /** Creates a row for the given section. A null link represents the section header. */
    SessionRow(Section section, Link link) {
        this.section = section;
        this.link = link;
        if (link != null && link.target instanceof ApplicationTarget) {
            ApplicationTarget app = (ApplicationTarget) link.target;
            targetText = WindowsCommandLine.format(app.value, app.arguments);
        } else {
            targetText = link == null ? "" : link.target.value;
        }
    }

    /** Manual insertion anchor for this projected row. */
    Object item() {
        return link == null ? section : link;
    }

    /** Return the underlying header or link identifier for selection restoration. */
    String id() {
        return link == null ? section.id : link.id;
    }

    /** Builds the visible rows from one immutable tab without changing its manual order. */
    static DefaultListModel<SessionRow> rows(Tab tab) {
        DefaultListModel<SessionRow> rows = new DefaultListModel<>();
        for (Section section : tab.sections) {
            rows.addElement(new SessionRow(section, null));
            for (Link link : LinkProjection.visibleLinks(tab, section)) {
                rows.addElement(new SessionRow(section, link));
            }
        }
        return rows;
    }
}
