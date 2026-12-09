package linkmanager.ui.swing;

import java.awt.Component;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JList;
import linkmanager.model.Link;

/** Formats link names and targets for display while keeping the rows as Link objects. */
final class LinkCellRenderer extends DefaultListCellRenderer {
    LinkCellRenderer() {
        putClientProperty("html.disable", Boolean.TRUE);
    }

    /** Renders a link using Swing's normal list selection and focus styling. */
    @Override
    public Component getListCellRendererComponent(JList<?> list, Object value, int index,
            boolean selected, boolean hasFocus) {
        Link link = (Link) value;
        String target = link.target;
        if (!link.arguments.isEmpty()) {
            target += " " + String.join(" ", link.arguments);
        }
        return super.getListCellRendererComponent(list, link.name + "  —  " + target, index, selected, hasFocus);
    }
}
