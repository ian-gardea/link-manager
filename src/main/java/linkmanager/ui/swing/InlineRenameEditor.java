package linkmanager.ui.swing;

import java.awt.*;
import java.awt.event.*;
import java.util.Collections;
import java.util.function.Supplier;
import javax.swing.*;
import linkmanager.application.session.SessionEditor;
import linkmanager.model.Tab;
import linkmanager.model.target.LinkTarget;

/** Native double-clicks open the item's dialog. Two deliberate clicks edit one field inline. */
final class InlineRenameEditor extends MouseAdapter {
    private final JTabbedPane tabs;
    private final Supplier<SessionEditor> source;
    private Object previous;
    private int previousColumn;
    private long time;

    InlineRenameEditor(JTabbedPane tabs, Supplier<SessionEditor> source) {
        this.tabs = tabs;
        this.source = source;
    }

    @Override public void mouseClicked(MouseEvent e) {
        if (!SwingUtilities.isLeftMouseButton(e) || e.isControlDown() || e.isShiftDown()) return;
        SessionEditor editor = source.get();
        int index = tabs.getSelectedIndex();
        Tab tab = editor.tabs().get(index);
        Rectangle bounds = tabs.getBoundsAt(index);
        SessionRow row = null;
        String name = tab.name;
        boolean fast = e.getClickCount() == 2;
        int fieldIndex = 0;
        if (e.getSource() == tabs) {
            if (!bounds.contains(e.getPoint())) return;
        } else {
            JList<?> list = (JList<?>) e.getSource();
            int i = list.locationToIndex(e.getPoint());
            if (i < 0 || !list.isSelectedIndex(i)) return;
            bounds = list.getCellBounds(i,i);
            row = (SessionRow) list.getModel().getElementAt(i);
            if (!bounds.contains(e.getPoint())) return;
            Font font = list.getFont();
            if (row.link == null) {
                name = row.section.name;
                font = font.deriveFont(Font.BOLD);
            } else if (!fast) {
                name = row.link.name;
                JScrollPane pane = (JScrollPane) tabs.getComponentAt(index);
                LinkHeader header = (LinkHeader) pane.getColumnHeader().getView();
                int column = header.getColumnModel().getColumnIndexAtX(e.getX());
                if (column < 0) return;
                fieldIndex = header.getColumnModel().getColumn(column).getModelIndex();
                Rectangle cell = header.getHeaderRect(column);
                bounds.x = cell.x;
                bounds.width = cell.width;
            }
            if (fieldIndex == 0 && (!fast || row.link == null)
                    && e.getX() > list.getFontMetrics(font).stringWidth(name) + 8) return;
        }
        if (fast) {
            previous = null;
            String command = row == null ? "Rename Tab" : row.link == null ? "Rename Section" : "Edit Link";
            new SessionEditingController(tabs, editor, tab, row, Collections.emptyList()).run(command);
            return;
        }
        Object item = row == null ? tab : row.item();
        long delay = e.getWhen() - time;
        boolean start = previous == item && previousColumn == fieldIndex
                && delay >= 500 && delay <= 1600;
        previousColumn = fieldIndex;
        previous = start ? null : item;
        time = e.getWhen();
        if (!start) return;
        SessionEditingController controller = new SessionEditingController(tabs, editor, tab, row, Collections.emptyList());
        if (fieldIndex == 1) {
            JPopupMenu choices = new JPopupMenu();
            for (LinkTarget.Kind kind : LinkTarget.Kind.values()) {
                JRadioButtonMenuItem choice = new JRadioButtonMenuItem(kind.name(), kind == row.link.target.kind);
                choice.addActionListener(event -> {
                    if (source.get() != editor) return;
                    try {
                        controller.editType(kind);
                    } catch (IllegalArgumentException invalid) {
                        JOptionPane.showMessageDialog(tabs, invalid.getMessage(), "Change link type", JOptionPane.ERROR_MESSAGE);
                    }
                });
                choices.add(choice);
            }
            choices.show(e.getComponent(), bounds.x, bounds.y + bounds.height);
            return;
        }
        boolean editTarget = fieldIndex == 2;
        String value = editTarget ? row.targetText : name;
        if (editTarget && (value.contains("\n") || value.contains("\r"))) {
            controller.run("Edit Link");
            return;
        }
        JTextField field = new JTextField(value);
        JLayeredPane layer = tabs.getRootPane().getLayeredPane();
        Rectangle rect = SwingUtilities.convertRectangle(e.getComponent(), bounds, layer);
        rect.width = Math.min(layer.getWidth() - rect.x, Math.max(130, rect.width));
        rect.height = Math.max(rect.height, field.getPreferredSize().height);
        field.setBounds(rect);
        Runnable close = () -> {
            layer.remove(field);
            layer.repaint();
        };
        field.addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent event) { close.run(); }
        });
        field.registerKeyboardAction(event -> {
            close.run();
            e.getComponent().requestFocusInWindow();
        }, KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_FOCUSED);
        field.addActionListener(event -> {
            try {
                if (source.get() == editor) {
                    if (editTarget) controller.editTarget(field.getText());
                    else controller.rename(field.getText());
                }
                close.run();
                e.getComponent().requestFocusInWindow();
            } catch (IllegalArgumentException invalid) {
                field.setToolTipText(invalid.getMessage());
                field.setBorder(BorderFactory.createLineBorder(Color.RED));
                field.selectAll();
            }
        });
        layer.add(field, JLayeredPane.POPUP_LAYER);
        field.selectAll();
        field.requestFocusInWindow();
    }
}
