package linkmanager.ui.swing;

import java.awt.*;
import java.awt.event.KeyEvent;
import javax.swing.*;

/** Run with assertions enabled against the built JAR, passing the Maven version as argument. */
public final class HelpCheck {
    /** Check keyboard access, guide reuse and the About version against the built resources. */
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JFrame frame = new JFrame();
            try {
                HelpMenu help = new HelpMenu(frame);
                assert help.getMnemonic() == KeyEvent.VK_H;
                assert help.getItem(1) == null;
                assert KeyStroke.getKeyStroke("F1").equals(help.getItem(0).getAccelerator());
                help.getItem(0).doClick(0);
                JDialog guide = (JDialog) frame.getOwnedWindows()[0];
                assert guide.isShowing() && guide.isResizable() && !guide.isModal();
                help.getItem(0).doClick(0);
                assert frame.getOwnedWindows().length == 1;
                JSplitPane split = (JSplitPane) guide.getContentPane().getComponent(0);
                JList<?> topics = (JList<?>) ((JScrollPane) split.getLeftComponent()).getViewport().getView();
                JEditorPane page = (JEditorPane) ((JScrollPane) split.getRightComponent()).getViewport().getView();
                assert topics.getModel().getSize() == 11;
                for (int i = 0; i < 11; i++) {
                    topics.setSelectedIndex(i);
                    String html = page.getText();
                    assert html.contains(topics.getSelectedValue().toString());
                    if (i == 9) assert html.contains("Ctrl+G") && html.contains("Ctrl+L");
                }
                JRootPane root = guide.getRootPane();
                root.getActionForKeyStroke(KeyStroke.getKeyStroke("ESCAPE")).actionPerformed(
                        new java.awt.event.ActionEvent(root, 0, "close"));
                assert !guide.isDisplayable();
                // Inspect each modal dialog during its nested event loop, then assert after it closes.
                StringBuilder result = new StringBuilder();
                SwingUtilities.invokeLater(() -> {
                    JDialog about = visibleChild(frame);
                    try {
                        JPanel panel = (JPanel) about.getContentPane().getComponent(0);
                        if (about.isModal() && !about.isResizable()) {
                            result.append(((JLabel) panel.getComponent(1)).getText());
                        }
                        SwingUtilities.invokeLater(() -> {
                            JDialog license = visibleChild(about);
                            try {
                                JScrollPane scroll = (JScrollPane) license.getContentPane().getComponent(0);
                                JTextArea text = (JTextArea) scroll.getViewport().getView();
                                if (text.getText().contains("END OF TERMS AND CONDITIONS")) result.append(" GPL");
                            } finally {
                                license.dispose();
                            }
                        });
                        ((JButton) panel.getComponent(6)).doClick(0);
                    } finally {
                        about.dispose();
                    }
                });
                help.getItem(2).doClick(0);
                assert result.toString().equals("Version " + args[0] + " GPL") : result;
            } finally {
                frame.dispose();
            }
        });
    }

    /** Locate the showing dialog among windows owned by the test frame. */
    private static JDialog visibleChild(Window owner) {
        for (Window child : owner.getOwnedWindows()) {
            if (child.isShowing()) return (JDialog) child;
        }
        throw new AssertionError("Missing dialog");
    }
}
