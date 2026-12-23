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
    /** Remember the last click target so clicks on different rows cannot form a rename gesture. */
    private Object previous;
    private int previousColumn;
    private long time;

    InlineRenameEditor(JTabbedPane tabs, Supplier<SessionEditor> source) {
        this.tabs = tabs;
        this.source = source;
    }

    /** Attach rename gestures to the tab strip or an individual link list. */
    void install(JComponent component) {
        component.addMouseListener(this);
        component.getInputMap().put(KeyStroke.getKeyStroke("F2"), "renameInline");
        component.getActionMap().put("renameInline", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) {
                editSelected(component, true);
            }
        });
        component.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "editSelected");
        component.getActionMap().put("editSelected", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) {
                editSelected(component, false);
            }
        });
    }

    /** Resolve keyboard editing against the current selection before choosing the editor. */
    private void editSelected(JComponent component, boolean inline) {
        int index = tabs.getSelectedIndex();
        if (index < 0 || !component.isEnabled() || !tabs.isEnabled()) return;
        previous = null;
        SessionEditor editor = source.get();
        Tab tab = editor.tabs().get(index);
        SessionRow row = null;
        Rectangle bounds = tabs.getBoundsAt(index);
        if (component != tabs) {
            JList<?> list = (JList<?>) component;
            int lead = list.getLeadSelectionIndex();
            if (lead < 0 || !list.isSelectedIndex(lead)) return;
            row = (SessionRow) list.getModel().getElementAt(lead);
            bounds = list.getCellBounds(lead, lead);
            JScrollPane pane = (JScrollPane) tabs.getComponentAt(index);
            LinkHeader header = (LinkHeader) pane.getColumnHeader().getView();
            bounds.width = Math.min(header.name.getWidth(), list.getVisibleRect().width);
            list.scrollRectToVisible(bounds);
        }
        if (inline) begin(component, editor, tab, row, bounds, 0);
        else openDialog(editor, tab, row);
    }

    /** Open the full editor for the captured tab and row. */
    private void openDialog(SessionEditor editor, Tab tab, SessionRow row) {
        String command = row == null ? "Rename Tab" : row.link == null ? "Rename Section" : "Edit Link";
        new SessionEditingController(tabs, editor, tab, row, Collections.emptyList()).run(command);
    }

    @Override public void mouseClicked(MouseEvent e) {
        if (!SwingUtilities.isLeftMouseButton(e) || e.isControlDown() || e.isShiftDown()) return;
        SessionEditor editor = source.get();
        int index = tabs.getSelectedIndex();
        Tab tab = editor.tabs().get(index);
        Rectangle bounds = tabs.getBoundsAt(index);
        SessionRow row = null;
        boolean fast = e.getClickCount() == 2;
        int fieldIndex = 0;
        if (e.getSource() == tabs) {
            if (!bounds.contains(e.getPoint())) return;
            tabs.requestFocusInWindow();
        } else {
            JList<?> list = (JList<?>) e.getSource();
            int i = list.locationToIndex(e.getPoint());
            if (i < 0 || !list.isSelectedIndex(i)) return;
            bounds = list.getCellBounds(i,i);
            row = (SessionRow) list.getModel().getElementAt(i);
            if (!bounds.contains(e.getPoint())) return;
            Font font = list.getFont();
            if (row.link == null) {
                font = font.deriveFont(Font.BOLD);
            } else if (!fast) {
                JScrollPane pane = (JScrollPane) tabs.getComponentAt(index);
                LinkHeader header = (LinkHeader) pane.getColumnHeader().getView();
                int column = header.getColumnModel().getColumnIndexAtX(e.getX());
                if (column < 0) return;
                fieldIndex = header.getColumnModel().getColumn(column).getModelIndex();
                Rectangle cell = header.getHeaderRect(column);
                bounds.x = cell.x;
                bounds.width = cell.width;
            }
            String name = row.link == null ? row.section.name : row.link.name;
            if (fieldIndex == 0 && (!fast || row.link == null)
                    && e.getX() > bounds.x + SessionRowRenderer.nameInset(row)
                            + list.getFontMetrics(font).stringWidth(name) + 8) return;
        }
        if (fast) {
            previous = null;
            openDialog(editor, tab, row);
            return;
        }
        Object item = row == null ? tab : row.item();
        long delay = e.getWhen() - time;
        boolean start = previous == item && previousColumn == fieldIndex
                && delay >= 500 && delay <= 1600;
        previousColumn = fieldIndex;
        previous = start ? null : item;
        time = e.getWhen();
        if (start) begin(e.getComponent(), editor, tab, row, bounds, fieldIndex);
    }

    /** Overlay an editor at the clicked cell and route accepted changes through the session controller. */
    private void begin(Component component, SessionEditor editor, Tab tab, SessionRow row,
            Rectangle bounds, int fieldIndex) {
        SessionEditingController controller = new SessionEditingController(tabs, editor, tab, row, Collections.emptyList());
        if (fieldIndex == 1) {
            JPopupMenu choices = new JPopupMenu();
            for (LinkTarget candidate : SessionEditingController.availableTargets(row.link.target)) {
                JRadioButtonMenuItem choice = new JRadioButtonMenuItem(candidate.kind.name(),
                        candidate.kind == row.link.target.kind);
                choice.addActionListener(event -> {
                    if (source.get() == editor) controller.editType(candidate);
                });
                choices.add(choice);
            }
            choices.show(component, bounds.x, bounds.y + bounds.height);
            return;
        }
        boolean editTarget = fieldIndex == 2;
        String name = row == null ? tab.name : row.link == null ? row.section.name : row.link.name;
        String value = editTarget ? row.targetText : name;
        if (editTarget && (value.contains("\n") || value.contains("\r"))) {
            controller.run("Edit Link");
            return;
        }
        JTextField field = new JTextField(value);
        JLayeredPane layer = tabs.getRootPane().getLayeredPane();
        Rectangle rect = SwingUtilities.convertRectangle(component, bounds, layer);
        if (row != null && fieldIndex == 0) {
            int inset = SessionRowRenderer.nameInset(row);
            rect.x += inset;
            rect.width -= inset;
        }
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
            component.requestFocusInWindow();
        }, KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_FOCUSED);
        field.addActionListener(event -> {
            try {
                if (source.get() == editor) {
                    if (editTarget) controller.editTarget(field.getText());
                    else controller.rename(field.getText());
                }
                close.run();
                component.requestFocusInWindow();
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
