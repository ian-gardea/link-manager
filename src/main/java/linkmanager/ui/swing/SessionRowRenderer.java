package linkmanager.ui.swing;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.MouseEvent;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.border.Border;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.ListCellRenderer;
import javax.swing.table.TableColumnModel;

/** Keeps section headings full width while aligning link fields with the header. */
final class SessionRowRenderer extends JPanel implements ListCellRenderer<SessionRow> {
    private static final long serialVersionUID = -1545814683636543414L;

    private final LinkHeader header;
    private static final int BAR_WIDTH = 3;
    private static final int LINK_INSET = 16;
    private static final Border NAME_PADDING = BorderFactory.createEmptyBorder(0, LINK_INSET, 0, 0);

    static int nameInset(SessionRow row) {
        return row.link == null ? 7 : LINK_INSET;
    }

    private static Color shade(Color base, Color ink, int percent) {
        int rest = 100 - percent;
        return new Color((base.getRed() * rest + ink.getRed() * percent) / 100,
                (base.getGreen() * rest + ink.getGreen() * percent) / 100,
                (base.getBlue() * rest + ink.getBlue() * percent) / 100);
    }
    private final DefaultListCellRenderer heading = new DefaultListCellRenderer();
    private final DefaultListCellRenderer[] fields = {
        new DefaultListCellRenderer(), new DefaultListCellRenderer(), new DefaultListCellRenderer()
    };

    SessionRowRenderer(LinkHeader header) {
        super(null);
        this.header = header;
        heading.putClientProperty("html.disable", Boolean.TRUE);
        for (DefaultListCellRenderer field : fields) {
            field.putClientProperty("html.disable", Boolean.TRUE);
            add(field);
        }
    }

    @Override public Component getListCellRendererComponent(JList<? extends SessionRow> list, SessionRow row,
            int index, boolean selected, boolean focus) {
        if (row.link == null) {
            heading.getListCellRendererComponent(list, row.section.name, index, selected, focus);
            heading.setFont(list.getFont().deriveFont(Font.BOLD));
            // Keep Swing's selection, drop highlight and focus border.
            if (!selected && heading.getBackground().equals(list.getBackground())) {
                heading.setBackground(shade(list.getBackground(), list.getForeground(), 10));
            }
            Color base = heading.getBackground();
            Color ink = heading.getForeground();
            Border bar = BorderFactory.createMatteBorder(0, BAR_WIDTH, 0, 0, shade(base, ink, 55));
            Border rule = BorderFactory.createMatteBorder(0, 0, 1, 0, shade(base, ink, 20));
            Border padding = BorderFactory.createEmptyBorder(1, nameInset(row) - BAR_WIDTH, 0, 0);
            heading.setBorder(BorderFactory.createCompoundBorder(heading.getBorder(),
                    BorderFactory.createCompoundBorder(rule, BorderFactory.createCompoundBorder(bar, padding))));
            return heading;
        }
        fields[0].getListCellRendererComponent(list, row.link.name, index, selected, focus);
        fields[0].setBorder(BorderFactory.createCompoundBorder(fields[0].getBorder(), NAME_PADDING));
        fields[1].getListCellRendererComponent(list, row.link.target.kind.name(), index, selected, false);
        fields[2].getListCellRendererComponent(list, row.targetText, index, selected, false);
        return this;
    }

    @Override public Dimension getPreferredSize() {
        return new Dimension(0, fields[0].getPreferredSize().height);
    }

    @Override public void doLayout() {
        TableColumnModel columns = header.getColumnModel();
        for (DefaultListCellRenderer field : fields) field.setBounds(0, 0, 0, 0);
        int x = 0;
        for (int i = 0; i < columns.getColumnCount(); i++) {
            int width = columns.getColumn(i).getWidth();
            fields[columns.getColumn(i).getModelIndex()].setBounds(x, 0, width, getHeight());
            x += width;
        }
    }

    /** Supply details for the rendered row without changing its display text. */
    String tooltip(JList<SessionRow> list, MouseEvent event) {
        int i = list.locationToIndex(event.getPoint());
        if (i < 0 || !list.getCellBounds(i, i).contains(event.getPoint())) return null;
        SessionRow row = list.getModel().getElementAt(i);
        TableColumnModel columns = header.getColumnModel();
        int col = columns.getColumnIndexAtX(event.getX());
        if (row.link == null || col < 0 || columns.getColumn(col) != header.target) return null;
        String value = row.targetText;
        return list.getFontMetrics(list.getFont()).stringWidth(value) + 4 > header.target.getWidth() ? value : null;
    }
}
