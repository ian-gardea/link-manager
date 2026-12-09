package linkmanager.ui.swing;

import java.awt.Dimension;
import java.nio.file.Path;
import java.util.List;
import javax.swing.DefaultListModel;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.border.TitledBorder;
import linkmanager.model.Link;
import linkmanager.model.Section;
import linkmanager.model.Tab;

/** Displays the session tabs, link list, and read-only notification pane. */
public final class MainWindow extends JFrame {
    /**
     * Builds and centers the initial window with the loaded session tabs.
     * Call on the Swing event dispatch thread. The caller controls when the window is shown.
     *
     * @param session the resolved startup session path shown in the notification pane
     * @param sessionTabs the ordered tabs and their contents loaded from the session
     */
    public MainWindow(Path session, List<Tab> sessionTabs) {
        super("Link Manager");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JTabbedPane tabs = new JTabbedPane();
        tabs.putClientProperty("html.disable", Boolean.TRUE);
        LinkCellRenderer renderer = new LinkCellRenderer();
        for (Tab tab : sessionTabs) {
            DefaultListModel<Link> rows = new DefaultListModel<>();
            for (Section section : tab.sections) {
                for (Link link : section.links) {
                    rows.addElement(link);
                }
            }
            JList<Link> links = new JList<>(rows);
            links.setCellRenderer(renderer);
            links.getAccessibleContext().setAccessibleName("Links");
            tabs.addTab(tab.name, new JScrollPane(links));
        }

        JTextArea notifications = new JTextArea("Startup session: " + session, 5, 40);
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
