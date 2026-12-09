package linkmanager.ui.swing;

import java.awt.Component;
import java.awt.Font;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JList;
import linkmanager.model.Link;

/** Renders section headers and the existing link name and target display. */
final class LinkCellRenderer extends DefaultListCellRenderer {
    LinkCellRenderer() {
        putClientProperty("html.disable", Boolean.TRUE);
    }

    /** Renders a row using Swing's normal list selection and focus styling. */
    @Override
    public Component getListCellRendererComponent(JList<?> list, Object value, int index,
            boolean selected, boolean hasFocus) {
        SessionRow row = (SessionRow) value;
        Link link = row.link;
        if (link == null) {
            super.getListCellRendererComponent(list, row.section.name, index, selected, hasFocus);
            setFont(getFont().deriveFont(Font.BOLD));
            return this;
        }
        String target = link.target;
        if (!link.arguments.isEmpty()) {
            target += " " + String.join(" ", link.arguments);
        }
        return super.getListCellRendererComponent(list, link.name + "  —  " + target, index, selected, hasFocus);
    }
}
