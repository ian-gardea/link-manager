package linkmanager.ui.swing;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.Scanner;
import javax.swing.*;

/** Owns the session window's Help commands and its single modeless guide. Use on the EDT. */
final class HelpMenu extends JMenu {
    private static final long serialVersionUID = -5673151543843652940L;

    private static final Properties APP = metadata();
    private final JFrame owner;
    /** Keep a reference so repeated requests can bring the existing instructions window forward. */
    private JDialog instructions;

    HelpMenu(JFrame owner) {
        super("Help");
        this.owner = owner;
        setMnemonic(KeyEvent.VK_H);
        JMenuItem guide = add("Instructions");
        guide.setAccelerator(KeyStroke.getKeyStroke("F1"));
        guide.addActionListener(e -> showInstructions());
        addSeparator();
        add("About").addActionListener(e -> showAbout());
    }

    /** Missing build metadata must not prevent access to the offline guide. */
    private static Properties metadata() {
        Properties values = new Properties();
        try (InputStream stream = HelpMenu.class.getResourceAsStream("/application.properties")) {
            if (stream != null) values.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
        } catch (IOException | IllegalArgumentException failure) {
            values.clear();
        }
        return values;
    }

    /** Read bundled UTF-8 text, keeping Help usable if a distribution is incomplete. */
    private static String resource(String path) {
        InputStream stream = HelpMenu.class.getResourceAsStream(path);
        if (stream == null) return "Unavailable (missing " + path + ")";
        try (Scanner input = new Scanner(stream, "UTF-8").useDelimiter("\\A")) {
            return input.hasNext() ? input.next().trim() : "Unavailable (empty " + path + ")";
        }
    }

    /** Each level has its own close action so Escape only dismisses the active dialog. */
    private static JDialog dialog(Window parent, String title, boolean modal, JComponent content) {
        JDialog window = new JDialog(parent, title);
        window.setModal(modal);
        window.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        JButton close = new JButton(modal ? "OK" : "Close");
        close.addActionListener(e -> window.dispose());
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        footer.add(close);
        window.add(content);
        window.add(footer, BorderLayout.SOUTH);
        window.getRootPane().setDefaultButton(close);
        window.getRootPane().registerKeyboardAction(e -> window.dispose(),
                KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        window.pack();
        Rectangle bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        window.setSize(Math.min(window.getWidth(), bounds.width), Math.min(window.getHeight(), bounds.height));
        window.setLocationRelativeTo(parent);
        return window;
    }

    /** Topic headings double as navigation labels, keeping the index in guide order. */
    private void showInstructions() {
        if (instructions != null && instructions.isDisplayable()) {
            instructions.toFront();
            instructions.requestFocus();
            return;
        }
        String[] pages = resource("/instructions.html").split("(?=<h2>)");
        DefaultListModel<String> titles = new DefaultListModel<>();
        for (String page : pages) {
            int end = page.indexOf("</h2>");
            titles.addElement(end > 4 ? page.substring(4, end) : "Instructions");
        }
        JList<String> topics = new JList<>(titles);
        topics.getAccessibleContext().setAccessibleName("Topics");
        topics.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JEditorPane article = new JEditorPane("text/html", "");
        article.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, true);
        article.setEditable(false);
        article.setMargin(new Insets(8, 16, 12, 16));
        topics.addListSelectionListener(e -> {
            int index = topics.getSelectedIndex();
            if (index >= 0 && !e.getValueIsAdjusting()) {
                article.setText(pages[index]);
                article.setCaretPosition(0);
            }
        });
        topics.setSelectedIndex(0);
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                new JScrollPane(topics), new JScrollPane(article));
        split.setPreferredSize(new Dimension(850, 500));
        split.setDividerLocation(topics.getPreferredSize().width + 28);
        instructions = dialog(owner, "Link Manager - Instructions", false, split);
        instructions.setVisible(true);
        topics.requestFocusInWindow();
    }

    /** Present the bundled version and license information with the project's address. */
    private void showAbout() {
        JPanel info = new JPanel(new GridLayout(0, 1, 0, 4));
        info.setBorder(BorderFactory.createEmptyBorder(12, 22, 4, 22));
        String name = APP.getProperty("name", "Link Manager");
        String project = APP.getProperty("url", "");
        JLabel title = new JLabel(name, ApplicationIcons.about(), SwingConstants.CENTER);
        title.setIconTextGap(8);
        title.setFont(title.getFont().deriveFont(Font.BOLD, title.getFont().getSize2D() + 5));
        info.add(title);
        info.add(new JLabel("Version " + APP.getProperty("version", "Unavailable"), SwingConstants.CENTER));
        info.add(new JLabel("Developed by " + APP.getProperty("author", "Unavailable"), SwingConstants.CENTER));
        info.add(new JLabel(APP.getProperty("copyright", ""), SwingConstants.CENTER));
        info.add(new JLabel("Requires Windows 7 or later and Java 8 or later", SwingConstants.CENTER));
        info.add(new JLabel("Running Java " + System.getProperty("java.version") + " ("
                + System.getProperty("os.arch") + ")", SwingConstants.CENTER));
        JButton license = new JButton("View GNU General Public License v3.0");
        JButton github = new JButton(project);
        github.setEnabled(!project.isEmpty());
        info.add(license);
        info.add(github);
        JDialog about = dialog(owner, "About " + name, true, info);
        about.setResizable(false);
        license.addActionListener(e -> {
            JTextArea text = new JTextArea(resource("/LICENSE"), 24, 72);
            text.setEditable(false);
            text.setLineWrap(true);
            text.setWrapStyleWord(true);
            text.setCaretPosition(0);
            dialog(about, "GNU General Public License v3.0", true, new JScrollPane(text)).setVisible(true);
        });
        github.addActionListener(e -> {
            try {
                Desktop.getDesktop().browse(URI.create(project));
            } catch (IOException | UnsupportedOperationException | SecurityException failure) {
                JOptionPane.showMessageDialog(about, "Could not open your browser. Visit " + project,
                        "Link Manager", JOptionPane.ERROR_MESSAGE);
            }
        });
        about.setVisible(true);
    }
}
