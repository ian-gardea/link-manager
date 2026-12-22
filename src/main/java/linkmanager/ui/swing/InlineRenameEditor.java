package linkmanager.ui.swing;

import java.awt.*;
import java.awt.event.*;
import java.util.Collections;
import java.util.function.Supplier;
import javax.swing.*;
import linkmanager.application.session.SessionEditor;
import linkmanager.model.Tab;

/** Starts a temporary name field after two deliberate clicks on the same identity. */
final class InlineRenameEditor extends MouseAdapter {
    private final JTabbedPane tabs;
    private final Supplier<SessionEditor> source;
    private Object previous;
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
        if (e.getSource() == tabs) {
            if (!bounds.contains(e.getPoint())) return;
        } else {
            JList<?> list = (JList<?>) e.getSource();
            int i = list.locationToIndex(e.getPoint());
            if (i < 0 || !list.isSelectedIndex(i)) return;
            bounds = list.getCellBounds(i,i);
            JScrollPane pane = (JScrollPane) tabs.getComponentAt(index);
            bounds.width = ((LinkHeader) pane.getColumnHeader().getView()).name.getWidth();
            row = (SessionRow) list.getModel().getElementAt(i);
            if (row.link == null || !bounds.contains(e.getPoint())
                    || e.getX() > list.getFontMetrics(list.getFont()).stringWidth(row.link.name) + 8) return;
        }
        Object item = row == null ? tab : row.link;
        long delay = e.getWhen() - time;
        boolean start = previous == item && delay >= 500 && delay <= 1600;
        previous = start ? null : item;
        time = e.getWhen();
        if (!start) return;
        SessionEditingController controller = new SessionEditingController(tabs, editor, tab, row, Collections.emptyList());
        JTextField field = new JTextField(row == null ? tab.name : row.link.name);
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
                if (source.get() == editor) controller.rename(field.getText());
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
