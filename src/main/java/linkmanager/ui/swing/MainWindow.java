package linkmanager.ui.swing;

import java.awt.Dimension;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.border.TitledBorder;

/** Displays the session tabs, link list, and read-only notification pane. */
public final class MainWindow extends JFrame {
    /**
     * Builds and centers the initial window with one empty Default tab.
     * Call on the Swing event dispatch thread. The caller controls when the window is shown.
     */
    public MainWindow() {
        super("Link Manager");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JList<String> links = new JList<>();
        links.getAccessibleContext().setAccessibleName("Links");
        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Default", new JScrollPane(links));

        JTextArea notifications = new JTextArea(5, 40);
        notifications.setEditable(false);
        notifications.getAccessibleContext().setAccessibleName("Notifications");
        JScrollPane notificationPane = new JScrollPane(notifications);
        notificationPane.setBorder(new TitledBorder("Notifications"));

        JSplitPane panes = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tabs, notificationPane);
        panes.setResizeWeight(1.0);
        panes.setPreferredSize(new Dimension(800, 520));
        setContentPane(panes);
        pack();
        setLocationRelativeTo(null);
    }
}
