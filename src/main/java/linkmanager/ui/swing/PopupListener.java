package linkmanager.ui.swing;

import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.Consumer;

/** Checks both mouse phases because the popup trigger varies by platform. */
final class PopupListener extends MouseAdapter {
    private final Consumer<MouseEvent> showPopup;

    /** Creates a listener that calls the supplied handler on a platform popup trigger. */
    PopupListener(Consumer<MouseEvent> showPopup) {
        this.showPopup = showPopup;
    }

    @Override
    public void mousePressed(MouseEvent event) {
        handlePopupTrigger(event);
    }

    @Override
    public void mouseReleased(MouseEvent event) {
        handlePopupTrigger(event);
    }

    /** Check both mouse phases because the platform determines which one triggers a popup. */
    private void handlePopupTrigger(MouseEvent event) {
        if (event.isPopupTrigger()) {
            showPopup.accept(event);
        }
    }
}
