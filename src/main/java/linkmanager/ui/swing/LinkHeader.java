package linkmanager.ui.swing;

import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Locale;
import java.util.function.Consumer;
import javax.swing.JList;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableColumnModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableColumn;
import linkmanager.application.port.WindowLayout;

/** A fixed header for the sectioned list. The last visible column fills spare space. */
final class LinkHeader extends JTableHeader {
    private static final long serialVersionUID = -5343828659547542214L;

    final TableColumn name = column(0, "Name", 240, 130);
    final TableColumn type = column(1, "Type", 90, 65);
    final TableColumn target = column(2, "Target", 320, 100);
    private final JList<SessionRow> list;
    /** Guard against resize callbacks triggered by the header's own width adjustments. */
    private boolean fitting;

    /** Give each column a stable model index so hidden columns can be restored. */
    private static TableColumn column(int id, String title, int width, int minimum) {
        TableColumn column = new TableColumn(id, width);
        column.setIdentifier(title);
        column.setHeaderValue(title);
        column.setMinWidth(minimum);
        return column;
    }

    /** Connect header gestures to sorting and report user width changes to the window. */
    LinkHeader(JList<SessionRow> list, Consumer<String> sort, Consumer<LinkHeader> resized) {
        super(new DefaultTableColumnModel());
        this.list = list;
        setReorderingAllowed(false);
        for (TableColumn column : new TableColumn[]{name, type, target}) {
            column.addPropertyChangeListener(event -> {
                if ("width".equals(event.getPropertyName()) && !fitting) {
                    column.setPreferredWidth(column.getWidth());
                    fit();
                    resized.accept(this);
                }
            });
        }
        addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                int index = columnAtPoint(event.getPoint());
                if (index < 0 || !SwingUtilities.isLeftMouseButton(event) || event.getClickCount() != 1
                        || getCursor().getType() == java.awt.Cursor.E_RESIZE_CURSOR) return;
                TableColumn column = columnModel.getColumn(index);
                sort.accept(column.getIdentifier().toString().toUpperCase(Locale.ROOT));
            }
        });
    }

    /** Restore persisted widths before fitting the final visible column. */
    void applyWidths(WindowLayout layout) {
        name.setPreferredWidth(layout.nameWidth);
        type.setPreferredWidth(layout.typeWidth);
        fit();
    }

    /** Rebuild the visible column sequence while retaining the individual column objects. */
    void showColumns(boolean showType, boolean showTarget) {
        while (columnModel.getColumnCount() > 0) columnModel.removeColumn(columnModel.getColumn(0));
        columnModel.addColumn(name);
        if (showType) columnModel.addColumn(type);
        if (showTarget) columnModel.addColumn(target);
        list.setFixedCellWidth(minimumWidth());
        fit();
    }

    /** Reflect the active ordering in the header labels. */
    void showSort(String mode) {
        for (TableColumn column : new TableColumn[]{name, type, target}) {
            String title = column.getIdentifier().toString();
            column.setHeaderValue(title + (title.equalsIgnoreCase(mode) ? "  ▲" : ""));
        }
        repaint();
    }

    /** Sum visible minima to determine when horizontal scrolling is necessary. */
    private int minimumWidth() {
        int width = 0;
        for (int i = 0; i < columnModel.getColumnCount(); i++) width += columnModel.getColumn(i).getMinWidth();
        return width;
    }

    @Override public java.awt.Dimension getPreferredSize() {
        // Let the viewport shrink below the previous combined column widths.
        return new java.awt.Dimension(minimumWidth(), super.getPreferredSize().height);
    }

    @Override public void setBounds(int x, int y, int width, int height) {
        super.setBounds(x, y, width, height);
        if (list != null) fit();
    }

    /** Allocate remaining width to the last visible column without violating its minimum. */
    private void fit() {
        int count = columnModel.getColumnCount();
        if (count == 0 || fitting) return;
        fitting = true;
        try {
            int remaining = getWidth() - minimumWidth();
            for (int i = 0; i < count; i++) {
                TableColumn column = columnModel.getColumn(i);
                int extra = Math.max(0, remaining);
                if (i < count - 1) extra = Math.min(extra, column.getPreferredWidth() - column.getMinWidth());
                column.setResizable(i < count - 1);
                column.setWidth(column.getMinWidth() + extra);
                remaining -= extra;
            }
            list.repaint();
        } finally {
            fitting = false;
        }
    }
}
