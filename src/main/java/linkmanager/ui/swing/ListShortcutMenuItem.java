package linkmanager.ui.swing;

import java.awt.event.KeyEvent;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.KeyStroke;

/** Scopes a list command's accelerator to its link list while allowing menu clicks anywhere. */
final class ListShortcutMenuItem extends JMenuItem {
    private static final long serialVersionUID = 194527136018189998L;

    private final JComponent focusList;

    /** Creates an item with the given label. A null list uses normal popup menu key handling. */
    ListShortcutMenuItem(String label, JComponent focusList) {
        super(label);
        this.focusList = focusList;
    }

    @Override
    protected boolean processKeyBinding(KeyStroke key, KeyEvent event, int condition, boolean pressed) {
        // Do not steal a window accelerator from a text field when this list has lost focus.
        if (condition == WHEN_IN_FOCUSED_WINDOW && focusList != null && !focusList.isFocusOwner()) {
            return false;
        }
        return super.processKeyBinding(key, event, condition, pressed);
    }
}
