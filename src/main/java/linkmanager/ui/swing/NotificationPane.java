package linkmanager.ui.swing;

import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.border.TitledBorder;
import linkmanager.application.port.OperationEvents;

/** Read-only notification history. Construct and publish on the EDT. */
final class NotificationPane extends JScrollPane implements OperationEvents {
    private static final long serialVersionUID = 1L;
    private final JTextArea messages;

    NotificationPane(String initial) {
        messages = new JTextArea(initial, 5, 40);
        messages.setEditable(false);
        messages.setLineWrap(true);
        messages.setWrapStyleWord(true);
        messages.getAccessibleContext().setAccessibleName("Notifications");
        setViewportView(messages);
        setBorder(new TitledBorder("Notifications"));
        PaneFocus.install(this, messages);
    }

    /** Reveal the latest entry while retaining earlier messages for scrolling. */
    @Override
    public void publish(String message) {
        messages.append("\n" + message);
        messages.setCaretPosition(messages.getDocument().getLength());
    }
}
