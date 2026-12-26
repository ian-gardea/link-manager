package linkmanager.ui.swing;

import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JScrollPane;
import javax.swing.border.Border;

/** Show keyboard focus even without a selected row or a visible text caret. */
final class PaneFocus {
    private PaneFocus() {}

    /** Reserve the same space on both transitions so rows never move on focus. */
    static void install(JScrollPane pane, JComponent view) {
        Border rest = BorderFactory.createEmptyBorder(2, 2, 2, 2);
        Border inner = pane.getBorder();
        pane.setBorder(BorderFactory.createCompoundBorder(rest, inner));
        view.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) {
                pane.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(view.getForeground(), 2), inner));
                pane.repaint();
            }

            @Override public void focusLost(FocusEvent event) {
                pane.setBorder(BorderFactory.createCompoundBorder(rest, inner));
                pane.repaint();
            }
        });
    }
}
