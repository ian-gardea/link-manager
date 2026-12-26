package linkmanager.ui.swing;

import java.awt.event.MouseEvent;
import java.io.ByteArrayInputStream;
import java.nio.file.*;
import java.util.*;
import javax.swing.*;
import linkmanager.SessionServices;
import linkmanager.application.port.WindowLayout;
import linkmanager.storage.settings.StartupSettings;
import linkmanager.application.session.*;
import linkmanager.model.*;
import linkmanager.model.target.ApplicationTarget;
import linkmanager.model.target.LinkTarget;
import linkmanager.model.target.WebTarget;
import linkmanager.storage.ledger.RecoveryLedger;
import linkmanager.storage.xml.SessionReader;
import linkmanager.storage.xml.SessionWriter;
import static linkmanager.model.SessionFixtures.*;

/** Standalone assertion suite with disposable Windows fixtures. Run with -ea. */
public final class EditingCheck {
    private static final String PASTED = "\"C:\\Program Files\\Tool.exe\" --open \"two words\" \"\"";
    private static final ApplicationTarget EXPECTED = new ApplicationTarget("C:\\Program Files\\Tool.exe",
            Arrays.asList("--open", "two words", ""), null);

    /** Exercise command pasting with both confirmation and cancellation against an existing link. */
    private static void pastedCommand(MainWindow frame, Link original, boolean command, boolean cancel) {
        SwingUtilities.invokeLater(() -> {
            for (java.awt.Window window : frame.getOwnedWindows()) {
                if (!(window instanceof JDialog) || !window.isShowing()) continue;
                JDialog dialog = (JDialog) window;
                try {
                    child(dialog, JTextField.class).setText("Tool");
                    JComboBox<?> type = child(dialog, JComboBox.class);
                    JTextArea value = child(dialog, JTextArea.class);
                    if (command) {
                        value.setText("");
                        type.setSelectedItem("CMD");
                    }
                    value.selectAll();
                    value.replaceSelection(PASTED);
                    assert type.getSelectedItem().equals(command ? "CMD" : "APP");
                    assert value.getText().equals(command ? PASTED : EXPECTED.value);
                    if (!command) {
                        ListModel<?> rows = child(dialog, JList.class).getModel();
                        assert rows.getSize() == EXPECTED.arguments.size();
                        for (int i = 0; i < rows.getSize(); i++) assert rows.getElementAt(i).equals(EXPECTED.arguments.get(i));
                    }
                    if (cancel) child(dialog, JOptionPane.class).setValue(JOptionPane.CANCEL_OPTION);
                    else dialog.getRootPane().getDefaultButton().doClick(0);
                } finally {
                    dialog.dispose();
                }
            }
        });
        Link result = new LinkDialog().show(frame, original);
        if (cancel) {
            assert result == null;
            return;
        }
        assert result != null;
        if (original != null) assert original.id.equals(result.id);
        if (command) assert result.target.kind == LinkTarget.Kind.CMD && result.target.value.equals(PASTED);
        else if (original != null && original.target instanceof ApplicationTarget) {
            String directory = ((ApplicationTarget) original.target).workingDirectory;
            assert result.target.equals(new ApplicationTarget(EXPECTED.value, EXPECTED.arguments, directory));
        }
        else assert result.target.equals(EXPECTED);
    }

    /** Replace application text and check how the editor handles arguments and type inference. */
    private static void replaceApplication(MainWindow frame, Link original, String replacement,
            LinkTarget.Kind expected, boolean cancel) {
        SwingUtilities.invokeLater(() -> {
            for (java.awt.Window window : frame.getOwnedWindows()) {
                if (!(window instanceof JDialog) || !window.isShowing()) continue;
                JDialog dialog = (JDialog) window;
                try {
                    JTextArea value = child(dialog, JTextArea.class);
                    JComboBox<?> type = child(dialog, JComboBox.class);
                    ListModel<?> arguments = child(dialog, JList.class).getModel();
                    if (original == null) {
                        child(dialog, JTextField.class).setText("Tool");
                        value.selectAll();
                        value.replaceSelection(PASTED);
                        assert arguments.getSize() == EXPECTED.arguments.size();
                    } else {
                        assert arguments.getSize() == 2;
                    }
                    value.selectAll();
                    value.replaceSelection(replacement);
                    assert expected.name().equals(type.getSelectedItem());
                    assert arguments.getSize() == 0;
                    if (cancel) {
                        type.setSelectedItem("APP");
                        assert arguments.getSize() == 0;
                        child(dialog, JOptionPane.class).setValue(JOptionPane.CANCEL_OPTION);
                    } else {
                        dialog.getRootPane().getDefaultButton().doClick(0);
                    }
                } finally {
                    dialog.dispose();
                }
            }
        });
        Link result = new LinkDialog().show(frame, original);
        if (original == null) {
            if (cancel) assert result == null;
            else assert result != null && result.target.equals(LinkTarget.of(expected.name(), replacement, Collections.emptyList(), null));
            return;
        }
        if (cancel) assert result == null;
        else {
            String directory = expected == LinkTarget.Kind.APP ? ((ApplicationTarget) original.target).workingDirectory : null;
            assert result.equals(new Link(original.id, original.name, expected.name(), replacement,
                    Collections.emptyList(), directory));
        }
        assert ((ApplicationTarget) original.target).arguments.equals(Arrays.asList("old", "args"));
    }

    /** Use a temporary directory tree to distinguish immediate files from nested entries. */
    private static void folderDrop(Path root) throws Exception {
        Path folder = Files.createDirectory(root.resolve("source"));
        assert SessionTransferHandler.enumerate(folder).isEmpty();
        Files.createFile(Files.createDirectory(folder.resolve("nested")).resolve("ignored"));
        Files.createFile(folder.resolve("z ☃.txt"));
        Files.createFile(folder.resolve("A.lnk"));
        List<Link> batch = SessionTransferHandler.enumerate(folder);
        assert batch.size() == 2 && batch.get(0).name.equals("A.lnk");
        assert batch.get(1).name.equals("z ☃.txt");
        for (int i = 0; i < 300; i++) Files.createFile(folder.resolve("file " + i));
        assert SessionTransferHandler.enumerate(folder).size() == 302;
        Files.createFile(folder.resolve("Tool.EXE"));
        assert SessionTransferHandler.enumerate(folder).stream().anyMatch(link ->
                link.name.equals("Tool.EXE") && link.target instanceof linkmanager.model.target.ApplicationTarget);
        try {
            SessionTransferHandler.enumerate(root.resolve("absent"));
            throw new AssertionError();
        } catch (NoSuchFileException expected) {
            // Missing folders must fail before publishing a batch.
        }
    }

    /** Locate commands by their visible labels, tolerating separators. */
    private static JMenuItem find(JPopupMenu menu, String label) {
        for (java.awt.Component item : menu.getComponents()) {
            if (item instanceof JMenuItem && label.equals(((JMenuItem) item).getText())) return (JMenuItem) item;
        }
        return null;
    }

    /** Check when automatic labels follow input and when manual names take precedence. */
    private static void suggestedName(MainWindow frame) {
        SwingUtilities.invokeLater(() -> {
            for (java.awt.Window window : frame.getOwnedWindows()) {
                if (!(window instanceof JDialog) || !window.isShowing()) continue;
                JDialog dialog = (JDialog) window;
                try {
                    JTextField name = child(dialog, JTextField.class);
                    JTextArea target = child(dialog, JTextArea.class);
                    target.setText("D:\\New Files\\report.txt");
                    assert name.getText().equals("report.txt");
                    target.setText("D:\\New Files\\");
                    assert name.getText().equals("New Files");
                    target.setText("https://example.org/path?q=test");
                    assert name.getText().equals("example.org");
                    child(dialog, JComboBox.class).setSelectedItem("CMD");
                    assert name.getText().isEmpty();
                    target.setText("ping example.org");
                    assert name.getText().equals("ping");
                    child(dialog, JComboBox.class).setSelectedItem("APP");
                    target.setText(PASTED);
                    assert name.getText().equals("Tool.exe");
                    name.setText("My shortcut");
                    target.setText("D:\\Different.exe");
                    assert name.getText().equals("My shortcut");
                    dialog.getRootPane().getDefaultButton().doClick(0);
                } finally {
                    dialog.dispose();
                }
            }
        });
        Link added = new LinkDialog().show(frame, null);
        assert added.name.equals("My shortcut") && added.target.value.equals("D:\\Different.exe");
    }

    /** Exercise typed and pasted addresses through the actual dialog listeners. */
    private static void enterWebAddress(MainWindow frame, Link original, String address, boolean paste) {
        SwingUtilities.invokeLater(() -> {
            for (java.awt.Window window : frame.getOwnedWindows()) {
                if (!(window instanceof JDialog) || !window.isShowing()) continue;
                JDialog dialog = (JDialog) window;
                try {
                    JTextArea target = child(dialog, JTextArea.class);
                    JComboBox<?> type = child(dialog, JComboBox.class);
                    assert "PATH".equals(type.getSelectedItem());
                    target.selectAll();
                    if (paste) target.replaceSelection(address);
                    else {
                        target.replaceSelection("");
                        for (char c : address.toCharArray()) target.append(String.valueOf(c));
                    }
                    assert "WEB".equals(type.getSelectedItem());
                    type.setSelectedItem("WEB");
                    assert address.equals(target.getText());
                    dialog.getRootPane().getDefaultButton().doClick(0);
                } finally {
                    dialog.dispose();
                }
            }
        });
        Link result = new LinkDialog().show(frame, original);
        assert result != null && result.target.equals(new WebTarget(address));
        assert result.name.equals(original == null ? "www.example.org" : original.name);
    }

    /** Check which target conversions are offered for the supplied entry. */
    private static void targetChoices(MainWindow frame, Link original) {
        String initialType = original == null ? "PATH" : original.target.kind.name();
        String path = "C:\\Program Files\\Example\\Example.txt";
        String initialValue = original == null ? path : original.target.value;
        boolean[] checked = {false};
        SwingUtilities.invokeLater(() -> {
            for (java.awt.Window dialog : frame.getOwnedWindows()) {
                if (!(dialog instanceof JDialog) || !dialog.isShowing()) continue;
                try {
                    JComboBox<?> type = child(dialog, JComboBox.class);
                    JTextArea value = child(dialog, JTextArea.class);
                    JTextField name = child(dialog, JTextField.class);
                    assert name.isEditable() && name.getText().equals(original == null ? "" : original.name);
                    assert initialType.equals(type.getSelectedItem());
                    assert value.getText().equals(initialValue);
                    assert type.getItemCount() == 4;
                    if ("CMD".equals(initialType)) {
                        value.insert("new ", 5);
                        value.append(" C:\\Temp\\file.txt");
                        assert "CMD".equals(type.getSelectedItem());
                    }
                    value.setText("D:\\New Files\\report.txt");
                    assert "PATH".equals(type.getSelectedItem());
                    type.setSelectedItem("APP");
                    assert "APP".equals(type.getSelectedItem()) && value.getText().isEmpty();
                    value.setText("D:\\New Files");
                    assert "PATH".equals(type.getSelectedItem());
                    type.setSelectedItem("WEB");
                    assert value.getText().isEmpty();
                    value.setText("HTTPS://example.org/tool.exe");
                    assert "WEB".equals(type.getSelectedItem()) && type.getItemCount() == 4;
                    type.setSelectedItem("PATH");
                    assert "PATH".equals(type.getSelectedItem()) && value.getText().isEmpty();
                    for (char c : "tool.EXE".toCharArray()) value.append(String.valueOf(c));
                    assert "APP".equals(type.getSelectedItem());
                    type.setSelectedItem("PATH");
                    assert value.getText().equals("tool.EXE");
                    value.setText("another.exe");
                    assert "APP".equals(type.getSelectedItem());
                    value.setText("https://example.org/");
                    assert "WEB".equals(type.getSelectedItem());
                    type.setSelectedItem("CMD");
                    assert value.getText().isEmpty() && type.getItemCount() == 4;
                    value.replaceSelection("https://example.org/");
                    assert "WEB".equals(type.getSelectedItem());
                    type.setSelectedItem("CMD");
                    value.setText(PASTED);
                    assert "CMD".equals(type.getSelectedItem()) && value.getText().equals(PASTED);
                    type.setSelectedItem("APP");
                    assert value.getText().equals(EXPECTED.value);
                    assert child(dialog, JList.class).getModel().getSize() == EXPECTED.arguments.size();
                    type.setSelectedItem("WEB");
                    assert value.getText().isEmpty();
                    assert child(dialog, JList.class).getModel().getSize() == 0;
                    if (original != null) assert name.getText().equals(original.name);
                    checked[0] = true;
                } finally {
                    dialog.dispose();
                }
            }
        });
        Link result = new LinkDialog().show(frame, original);
        assert checked[0] && result == null;
    }

    /** Simulate a rename gesture and check the editor against the original selection. */
    private static void fastRename(MainWindow frame, SessionEditor editor, JComponent source,
            int x, int y, boolean cancel) {
        boolean tab = source instanceof JTabbedPane;
        Tab original = editor.tabs().get(0);
        String name = tab ? original.name : original.sections.get(0).name;
        boolean[] opened = {false};
        SwingUtilities.invokeLater(() -> {
            for (java.awt.Window window : frame.getOwnedWindows()) {
                if (!(window instanceof JDialog) || !window.isShowing()) continue;
                JDialog dialog = (JDialog) window;
                try {
                    JTextField input = child(dialog, JTextField.class);
                    opened[0] = name.equals(input.getText());
                    input.setText("Renamed by dialog");
                    if (cancel) child(dialog, JOptionPane.class).setValue(JOptionPane.CANCEL_OPTION);
                    else dialog.getRootPane().getDefaultButton().doClick(0);
                } finally {
                    dialog.dispose();
                }
            }
        });
        for (int click = 1; click <= 2; click++) {
            source.dispatchEvent(new MouseEvent(source, MouseEvent.MOUSE_CLICKED, 30000 + click * 100,
                    0, x, y, click, false, MouseEvent.BUTTON1));
        }
        assert opened[0];
        if (!cancel) {
            Tab changed = editor.tabs().get(0);
            assert "Renamed by dialog".equals(tab ? changed.name : changed.sections.get(0).name);
            editor.undo();
        }
        assert editor.tabs().get(0).equals(original) && !editor.hasPendingChanges();
    }

    /** Exercise the actual Swing listeners without sending global keyboard or mouse input. */
    private static void interaction(MainWindow frame, SessionEditor editor) {
        suggestedName(frame);
        Link savedPath = new Link("url-test", "Saved name", "PATH", "D:\\old.txt", Collections.emptyList(), null);
        enterWebAddress(frame, savedPath, "https://example.org/a?q=1&b=2", false);
        enterWebAddress(frame, savedPath, "  https://example.org/page  ", true);
        enterWebAddress(frame, null, "www.example.org/page", false);
        enterWebAddress(frame, savedPath, "example.org/page", true);
        assert WebTarget.address(" www.example.org/page ").equals("https://www.example.org/page");
        pastedCommand(frame, null, false, false);
        pastedCommand(frame, null, true, false);
        Link website = new Link("site", "Site", "WEB", "https://example.org", Collections.emptyList(), null);
        Link application = new Link("app", "Tool", "APP", "old.exe", Arrays.asList("old", "args"), "D:\\Work");
        pastedCommand(frame, website, false, false);
        pastedCommand(frame, application, false, true);
        assert ((ApplicationTarget) application.target).arguments.equals(Arrays.asList("old", "args"));
        pastedCommand(frame, application, false, false);
        replaceApplication(frame, application, "https://example.org/tool.exe", LinkTarget.Kind.WEB, false);
        replaceApplication(frame, application, "D:\\New Files\\notes.txt", LinkTarget.Kind.PATH, false);
        replaceApplication(frame, application, "D:\\New Tools\\tool.exe", LinkTarget.Kind.APP, false);
        replaceApplication(frame, null, "D:\\New Tools\\tool.exe", LinkTarget.Kind.APP, false);
        replaceApplication(frame, null, "https://example.org/tool.exe", LinkTarget.Kind.WEB, false);
        replaceApplication(frame, null, "D:\\New Files\\notes.txt", LinkTarget.Kind.PATH, false);
        replaceApplication(frame, null, "https://example.org/", LinkTarget.Kind.WEB, true);
        replaceApplication(frame, null, "D:\\notes.txt", LinkTarget.Kind.PATH, true);
        replaceApplication(frame, application, "\"D:\\New Tools\\tool.exe\"", LinkTarget.Kind.APP, true);
        replaceApplication(frame, application, "https://example.org/", LinkTarget.Kind.WEB, true);
        List<Link> dropped = SessionTransferHandler.textLinks(PASTED + "\r\nhttps://example.org/file.exe\n"
                + "C:\\Program Files\\Tool.exe --open \"two words\" \"\"\nC:\\Notes.txt");
        assert dropped.size() == 4 && dropped.get(0).target.equals(EXPECTED);
        assert dropped.get(1).target.kind == LinkTarget.Kind.WEB;
        assert dropped.get(2).target.equals(EXPECTED) && dropped.get(3).target.kind == LinkTarget.Kind.PATH;
        assert dropped.get(0).name.equals("Tool.exe") && dropped.get(2).name.equals("Tool.exe");
        assert dropped.get(1).name.equals("example.org");
        assert dropped.get(3).name.equals("Notes.txt");
        List<Link> addresses = SessionTransferHandler.textLinks("www.example.org\nexample.org/file.exe?x=1&y=2\nreport.pdf");
        assert addresses.get(0).target.equals(new WebTarget("www.example.org"));
        assert addresses.get(0).name.equals("www.example.org");
        assert addresses.get(1).target.equals(new WebTarget("example.org/file.exe?x=1&y=2"));
        assert addresses.get(1).name.equals("example.org");
        assert addresses.get(2).target.kind == LinkTarget.Kind.PATH;
        List<Link> text = SessionTransferHandler.textLinks("\"D:\\New Files\\Quarterly report.pdf\"\nplain text");
        assert text.get(0).name.equals("Quarterly report.pdf");
        assert text.get(1).name.equals("plain text");
        targetChoices(frame, null);
        targetChoices(frame, new Link("7", "Command", "CMD", "echo hello", Collections.emptyList(), null));
        targetChoices(frame, new Link("6", "Tool", "PATH", "C:\\tool.exe", Collections.emptyList(), null));
        targetChoices(frame, new Link("4", "File", "PATH", "C:\\custom.txt", Collections.emptyList(), null));
        targetChoices(frame, new Link("5", "Example", "WEB", "https://example.org/link-5", Collections.emptyList(), null));
        JTabbedPane tabs = (JTabbedPane) ((JSplitPane) frame.getContentPane()).getTopComponent();
        JList<?> list = (JList<?>) ((JScrollPane) tabs.getSelectedComponent()).getViewport().getView();
        list.setSelectedIndices(new int[]{1,2});
        JScrollPane pane = (JScrollPane) tabs.getSelectedComponent();
        LinkHeader header = (LinkHeader) pane.getColumnHeader().getView();
        JMenu view = frame.getJMenuBar().getMenu(2);
        assert view.getText().equals("View") && header.getColumnModel().getColumnCount() == 3;
        assert header.getWidth() == pane.getViewport().getWidth() && header.getWidth() > 0;
        int width = header.name.getWidth();
        header.dispatchEvent(new MouseEvent(header, MouseEvent.MOUSE_PRESSED, 800, 0,
                width - 1, 5, 1, false, MouseEvent.BUTTON1));
        header.dispatchEvent(new MouseEvent(header, MouseEvent.MOUSE_DRAGGED, 810, MouseEvent.BUTTON1_DOWN_MASK,
                width + 14, 5, 0, false, MouseEvent.NOBUTTON));
        header.dispatchEvent(new MouseEvent(header, MouseEvent.MOUSE_RELEASED, 820, 0,
                width + 14, 5, 1, false, MouseEvent.BUTTON1));
        assert header.name.getWidth() == width + 15;
        assert header.getColumnModel().getTotalColumnWidth() == header.getWidth();
        view.getItem(0).doClick(0);
        assert header.getColumnModel().getColumn(1) == header.target;
        view.getItem(1).doClick(0);
        assert header.getColumnModel().getColumnCount() == 1 && header.name.getWidth() == header.getWidth();
        view.getItem(0).doClick(0);
        assert header.getColumnModel().getColumn(1) == header.type;
        view.getItem(1).doClick(0);
        assert header.name.getWidth() == width + 15 && !editor.hasPendingChanges();
        int fullWidth = header.getWidth();
        header.setSize(330, header.getHeight());
        assert header.target.getWidth() == 100;
        SessionRow first = frame.listAt(0).getModel().getElementAt(1);
        MouseEvent hover = new MouseEvent(list, MouseEvent.MOUSE_MOVED, 850, 0,
                header.getHeaderRect(2).x + 5, list.getCellBounds(1, 1).y + 2, 0, false);
        assert first.link.target.value.equals(list.getToolTipText(hover));
        header.setSize(fullWidth, header.getHeight());
        assert list.getToolTipText(hover) == null;
        header.dispatchEvent(new MouseEvent(header, MouseEvent.MOUSE_CLICKED, 900, 0,
                header.getHeaderRect(2).x + 10, 5, 1, false, MouseEvent.BUTTON1));
        assert editor.tabs().get(0).sort.equals("TARGET");
        editor.undo();
        assert !editor.hasPendingChanges() && list.getSelectedIndices().length == 2;
        java.awt.Rectangle cell = list.getCellBounds(1,1);
        java.awt.event.MouseEvent popup = new java.awt.event.MouseEvent(list,
                java.awt.event.MouseEvent.MOUSE_RELEASED, 1000, 0, 4, cell.y + 2, 1, true,
                java.awt.event.MouseEvent.BUTTON3);
        for (java.awt.event.MouseListener listener : list.getMouseListeners()) {
            if (listener instanceof PopupListener) listener.mouseReleased(popup);
        }
        MenuElement[] path = MenuSelectionManager.defaultManager().getSelectedPath();
        JPopupMenu context = (JPopupMenu) path[0];
        assert find(context, "Run Links").isEnabled();
        assert find(context,"Edit Link") == null;
        assert find(context,"Move to Tab") != null;
        assert list.getSelectedIndices().length == 2;
        context.setVisible(false);
        SessionEditor.Revision original = editor.revision();
        SwingUtilities.invokeLater(() -> {
            for (java.awt.Window owned : frame.getOwnedWindows()) {
                if (owned instanceof JDialog && owned.isShowing()) owned.dispose();
            }
        });
        find(context,"Delete Links").doClick(0);
        assert editor.revision() == original && list.getSelectedIndices().length == 2;
        list.setSelectedIndex(1);
        for (java.awt.event.MouseListener listener : list.getMouseListeners()) {
            if (listener instanceof PopupListener) listener.mouseReleased(popup);
        }
        JPopupMenu single = (JPopupMenu) MenuSelectionManager.defaultManager().getSelectedPath()[0];
        assert find(single, "Run Link").isEnabled();
        assert find(single, "Edit Link").isEnabled() && find(single, "Rename Link") == null;
        assert find(single, "Delete Link").getActionCommand().equals("Delete Selected Links");
        single.setVisible(false);
        for (java.awt.event.MouseListener listener : list.getMouseListeners()) {
            if (!(listener instanceof InlineRenameEditor)) continue;
            int targetX = header.getHeaderRect(2).x + 5;
            int typeX = header.getHeaderRect(1).x + 5;
            for (int x : new int[]{4, typeX, targetX}) {
                boolean[] opened = {false};
                SwingUtilities.invokeLater(() -> {
                    for (java.awt.Window window : frame.getOwnedWindows()) {
                        if (!(window instanceof JDialog) || !window.isShowing()) continue;
                        opened[0] = "Edit Link".equals(((JDialog) window).getTitle())
                                && first.link.name.equals(child(window, JTextField.class).getText())
                                && first.link.target.value.equals(child(window, JTextArea.class).getText());
                        window.dispose();
                    }
                });
                for (int click = 1; click <= 2; click++) {
                    listener.mouseClicked(new MouseEvent(list, MouseEvent.MOUSE_CLICKED, 6000 + click * 100,
                            0, x, cell.y + 2, click, false, MouseEvent.BUTTON1));
                }
                assert opened[0] && editor.revision() == original;
            }
            for (int click = 1; click <= 2; click++) {
                listener.mouseClicked(new MouseEvent(list, MouseEvent.MOUSE_CLICKED, 8000 + click * 800,
                        0, typeX, cell.y + 2, 1, false, MouseEvent.BUTTON1));
            }
            JPopupMenu types = (JPopupMenu) MenuSelectionManager.defaultManager().getSelectedPath()[0];
            assert find(types, "PATH").isSelected() && types.getComponentCount() == 1;
            assert find(types, "APP") == null;
            assert find(types, "WEB") == null && find(types, "CMD") == null;
            types.setVisible(false);
            editor.commands(0).editLink(first.section, first.link, first.link.name,
                    new linkmanager.model.target.PathTarget("D:\\Tools\\test.EXE"));
            list.setSelectedIndex(1);
            for (int click = 1; click <= 2; click++) {
                listener.mouseClicked(new MouseEvent(list, MouseEvent.MOUSE_CLICKED, 10000 + click * 800,
                        0, typeX, cell.y + 2, 1, false, MouseEvent.BUTTON1));
            }
            types = (JPopupMenu) MenuSelectionManager.defaultManager().getSelectedPath()[0];
            assert find(types, "CMD") != null && find(types, "APP") != null;
            types.setVisible(false);
            find(types, "APP").doClick(0);
            SessionRow appRow = frame.listAt(0).getModel().getElementAt(1);
            assert appRow.link.target.kind == LinkTarget.Kind.APP;
            assert appRow.targetText.equals("\"D:\\Tools\\test.EXE\"");
            try {
                assert SessionReader.read(new ByteArrayInputStream(SessionWriter.encode(editor.tabs()))).equals(editor.tabs());
            } catch (java.io.IOException failure) {
                throw new AssertionError(failure);
            }
            list.setSelectedIndex(1);
            for (int click = 1; click <= 2; click++) {
                listener.mouseClicked(new MouseEvent(list, MouseEvent.MOUSE_CLICKED, 9000 + click * 800,
                        0, targetX, cell.y + 2, 1, false, MouseEvent.BUTTON1));
            }
            JTextField command = (JTextField) frame.getLayeredPane().getComponentsInLayer(JLayeredPane.POPUP_LAYER)[0];
            assert command.getText().equals(appRow.targetText);
            command.setText("\"D:\\New Tools\\tool.exe\" --file \"two words\" \"\"");
            command.postActionEvent();
            SessionRow updated = frame.listAt(0).getModel().getElementAt(1);
            ApplicationTarget app = (ApplicationTarget) updated.link.target;
            assert app.value.equals("D:\\New Tools\\tool.exe");
            assert app.arguments.equals(Arrays.asList("--file", "two words", ""));
            assert updated.targetText.equals("\"D:\\New Tools\\tool.exe\" \"--file\" \"two words\" \"\"");
            editor.undo();
            editor.undo();
            editor.undo();
            assert !editor.hasPendingChanges();
            String[] targets = {"https://example.org/file.exe", "D:\\Tools\\New.EXE", "D:\\Notes.txt",
                    "www.example.org", "example.org/file.exe", "example.org/page?q=1&b=2"};
            String[] kinds = {"WEB", "APP", "PATH", "WEB", "WEB", "WEB"};
            for (int i = 0; i < targets.length; i++) {
                list.setSelectedIndex(1);
                for (int click = 1; click <= 2; click++) {
                    listener.mouseClicked(new MouseEvent(list, MouseEvent.MOUSE_CLICKED,
                            10000 + i * 2000 + click * 800, 0, targetX, cell.y + 2,
                            1, false, MouseEvent.BUTTON1));
                }
                JTextField target = (JTextField) frame.getLayeredPane().getComponentsInLayer(JLayeredPane.POPUP_LAYER)[0];
                assert target.getText().equals(first.link.target.value);
                target.setText(targets[i]);
                target.postActionEvent();
                Link changed = editor.tabs().get(0).sections.get(0).links.get(0);
                assert changed.target.kind.name().equals(kinds[i]) && changed.target.value.equals(targets[i]);
                assert changed.name.equals(first.link.name) && changed.entryKey.equals(first.link.entryKey);
                if (changed.target.kind == LinkTarget.Kind.WEB) {
                    list.setSelectedIndex(1);
                    for (int click = 0; click < 2; click++) {
                        listener.mouseClicked(new MouseEvent(list, MouseEvent.MOUSE_CLICKED,
                                12000 + click * 800, 0, typeX, cell.y + 2, 1, false, MouseEvent.BUTTON1));
                    }
                    JPopupMenu webTypes = (JPopupMenu) MenuSelectionManager.defaultManager().getSelectedPath()[0];
                    assert find(webTypes, "WEB").isSelected() && find(webTypes, "CMD") == null;
                    assert find(webTypes, "PATH") == null && find(webTypes, "APP") == null;
                    webTypes.setVisible(false);
                }
                editor.undo();
                assert !editor.hasPendingChanges();
            }
            list.setSelectedIndex(1);
            SessionEditor.Revision beforeRename = editor.revision();
            for (int pass = 0; pass < 2; pass++) {
                for (int click = 0; click < 2; click++) {
                    listener.mouseClicked(new java.awt.event.MouseEvent(list, java.awt.event.MouseEvent.MOUSE_CLICKED,
                            2000 + pass * 2000 + click * 800, 0, 4, cell.y + 2, 1, false,
                            java.awt.event.MouseEvent.BUTTON1));
                }
                JTextField field = (JTextField) frame.getLayeredPane().getComponentsInLayer(JLayeredPane.POPUP_LAYER)[0];
                field.setText("Inline");
                if (pass == 0) {
                    field.getActionForKeyStroke(KeyStroke.getKeyStroke("ESCAPE")).actionPerformed(
                            new java.awt.event.ActionEvent(field,0,"escape"));
                    assert editor.revision() == beforeRename;
                } else {
                    field.postActionEvent();
                    assert editor.tabs().get(0).sections.get(0).links.get(0).name.equals("Inline");
                    editor.undo();
                }
            }
        }
        Section section = editor.tabs().get(0).sections.get(0);
        for (int pass = 0; pass < 2; pass++) {
            list.setSelectedIndex(0);
            SessionEditor.Revision before = editor.revision();
            for (int click = 0; click < 2; click++) {
                list.dispatchEvent(new MouseEvent(list, MouseEvent.MOUSE_CLICKED,
                        20000 + pass * 2000 + click * 800, 0, 4, 3, 1, false, MouseEvent.BUTTON1));
                assert list.getSelectedIndices().length == section.links.size() + 1;
            }
            JTextField field = (JTextField) frame.getLayeredPane().getComponentsInLayer(JLayeredPane.POPUP_LAYER)[0];
            assert field.getText().equals(section.name);
            field.setText("New section name");
            if (pass == 0) {
                field.getActionForKeyStroke(KeyStroke.getKeyStroke("ESCAPE")).actionPerformed(
                        new java.awt.event.ActionEvent(field, 0, "escape"));
                assert editor.revision() == before;
            } else {
                field.postActionEvent();
                Section renamed = editor.tabs().get(0).sections.get(0);
                assert renamed.name.equals("New section name") && renamed.links.equals(section.links);
                editor.undo();
                assert editor.tabs().get(0).sections.get(0).equals(section);
            }
        }
        java.awt.Rectangle tabBounds = tabs.getBoundsAt(0);
        int tabX = tabBounds.x + tabBounds.width / 2;
        int tabY = tabBounds.y + tabBounds.height / 2;
        for (boolean cancel : new boolean[]{true, false}) {
            list.setSelectedIndex(0);
            fastRename(frame, editor, list, 4, 3, cancel);
            fastRename(frame, editor, tabs, tabX, tabY, cancel);
        }
        for (int click = 0; click < 2; click++) {
            tabs.dispatchEvent(new MouseEvent(tabs, MouseEvent.MOUSE_CLICKED, 32000 + click * 800,
                    0, tabX, tabY, 1, false, MouseEvent.BUTTON1));
        }
        JTextField tabName = (JTextField) frame.getLayeredPane().getComponentsInLayer(JLayeredPane.POPUP_LAYER)[0];
        assert tabName.getText().equals(editor.tabs().get(0).name);
        tabName.setText("Inline tab");
        tabName.postActionEvent();
        assert editor.tabs().get(0).name.equals("Inline tab");
        editor.undo();
        Tab beforeF2 = editor.tabs().get(0);
        for (int item = 0; item < 3; item++) {
            JComponent component = item == 2 ? tabs : list;
            if (item == 0) {
                list.setSelectedIndex(0);
                list.dispatchEvent(new MouseEvent(list, MouseEvent.MOUSE_CLICKED, 40000,
                        0, 4, 3, 1, false, MouseEvent.BUTTON1));
                assert list.getSelectedIndices().length == section.links.size() + 1;
            } else if (item == 1) {
                list.setSelectedIndex(1);
            }
            String expectedName = item == 0 ? section.name : item == 1 ? first.link.name : beforeF2.name;
            boolean linkSelected = item == 1;
            boolean[] opened = {false};
            SwingUtilities.invokeLater(() -> {
                for (java.awt.Window window : frame.getOwnedWindows()) {
                    if (!(window instanceof JDialog) || !window.isShowing()) continue;
                    JDialog dialog = (JDialog) window;
                    try {
                        opened[0] = expectedName.equals(child(dialog, JTextField.class).getText())
                                && linkSelected == "Edit Link".equals(dialog.getTitle());
                    } finally {
                        dialog.dispose();
                    }
                }
            });
            Action enter = component.getActionMap().get(component.getInputMap().get(KeyStroke.getKeyStroke("ENTER")));
            enter.actionPerformed(new java.awt.event.ActionEvent(component, 0, "ENTER"));
            assert opened[0] && editor.tabs().get(0).equals(beforeF2);
            Action action = component.getActionMap().get(component.getInputMap().get(KeyStroke.getKeyStroke("F2")));
            assert action != null;
            action.actionPerformed(new java.awt.event.ActionEvent(component, 0, "F2"));
            JTextField field = (JTextField) frame.getLayeredPane().getComponentsInLayer(JLayeredPane.POPUP_LAYER)[0];
            assert field.getSelectedText().equals(expectedName);
            field.setText("F2 rename");
            field.postActionEvent();
            Tab changed = editor.tabs().get(0);
            Section changedSection = changed.sections.get(0);
            assert "F2 rename".equals(item == 0 ? changedSection.name : item == 1 ? changedSection.links.get(0).name : changed.name);
            editor.undo();
            assert editor.tabs().get(0).equals(beforeF2);
        }
        JMenu edit = frame.getJMenuBar().getMenu(1);
        find(edit.getPopupMenu(),"Add Tab").doClick(0);
        assert tabs.getTabCount() == 21 && tabs.getSelectedIndex() == 1;
        String description = " \"Tab " + editor.tabs().get(1).name + " added\"";
        JMenuItem undo = find(edit.getPopupMenu(), "Undo" + description);
        assert undo.isEnabled() && KeyStroke.getKeyStroke("ctrl Z").equals(undo.getAccelerator());
        undo.doClick(0);
        assert !find(edit.getPopupMenu(), "Undo").isEnabled();
        assert tabs.getTabCount() == 20;
        JMenuItem redo = find(edit.getPopupMenu(), "Redo" + description);
        assert redo.isEnabled() && KeyStroke.getKeyStroke("ctrl Y").equals(redo.getAccelerator());
        redo.doClick(0);
        assert tabs.getTabCount() == 21 && !find(edit.getPopupMenu(), "Redo").isEnabled();
        assert child(frame, JTextArea.class).getText().contains("Redid \"Tab ");
        find(edit.getPopupMenu(), "Undo" + description).doClick(0);
        tabs.setSelectedIndex(0);
        assert !editor.hasPendingChanges();
        deleteShortcut(frame, editor, tabs);
        editor.commands(0).renameTab("First change");
        editor.commands(0).renameTab("Second change");
        editor.undo();
        for (int answer : new int[]{JOptionPane.CANCEL_OPTION, JOptionPane.OK_OPTION}) {
            assert editor.canUndo() && editor.canRedo();
            boolean[] warned = {false};
            SwingUtilities.invokeLater(() -> {
                for (java.awt.Window w : frame.getOwnedWindows()) {
                    if (!w.isShowing()) continue;
                    JOptionPane prompt = child(w, JOptionPane.class);
                    if (prompt == null) continue;
                    String message = prompt.getMessage().toString();
                    warned[0] = message.contains("Undo and Redo") && message.contains("cannot be undone")
                            && message.contains("Save");
                    prompt.setValue(answer);
                }
            });
            frame.undo(true);
            assert warned[0];
        }
        assert !editor.canUndo() && !editor.canRedo() && !editor.hasPendingChanges();
        frame.listAt(0).requestFocusInWindow();
        Link one = link("", "Twin");
        Link twin = link("", "Twin");
        assert one.equals(twin);
        Section pair = new Section("pair", "Pair", Arrays.asList(one, twin));
        JList<SessionRow> duplicates = new JList<>(new SessionRow[]{
                new SessionRow(pair, one), new SessionRow(pair, twin)});
        SessionEditingController.selectMoved(duplicates, Collections.singletonList(twin));
        assert duplicates.getSelectedIndices().length == 1 && duplicates.getSelectedValue().link == twin;
        System.out.println("Swing commands passed");
    }

    /** Exercise deletion through focused components so accelerator routing is covered. */
    private static void deleteShortcut(MainWindow frame, SessionEditor editor, JTabbedPane tabs) {
        List<Tab> original = editor.tabs();
        List<Section> sections = original.get(0).sections;
        JList<SessionRow> list = frame.listAt(0);
        list.setSelectedIndex(0);
        SessionMenuBuilder menus = new SessionMenuBuilder(frame, tabs);
        frame.validate();
        JPopupMenu header = menus.createListMenu(new MouseEvent(list, MouseEvent.MOUSE_RELEASED,
                0, 0, 3, 3, 1, true), list, original.get(0), true);
        assert KeyStroke.getKeyStroke("DELETE").equals(find(header, "Delete Section and Links").getAccelerator());
        assert KeyStroke.getKeyStroke("shift DELETE").equals(find(header, "Delete Section and Merge").getAccelerator());
        assert KeyStroke.getKeyStroke("DELETE").equals(find(menus.createTabMenu(original.get(0)), "Delete Tab").getAccelerator());
        list.dispatchEvent(new MouseEvent(list, MouseEvent.MOUSE_CLICKED, 50000,
                0, 4, 3, 1, false, MouseEvent.BUTTON1));
        assert list.getSelectedIndices().length == sections.get(0).links.size() + 1;
        pressDelete(frame, list, "Delete Section and Links", JOptionPane.CANCEL_OPTION);
        assert editor.tabs().equals(original) && list.isSelectedIndex(0);
        pressDelete(frame, list, "Delete Section and Links", JOptionPane.OK_OPTION);
        assert editor.tabs().get(0).sections.equals(sections.subList(1, sections.size()));
        editor.undo();
        assert editor.tabs().equals(original);

        list.setSelectedIndex(sections.get(0).links.size() + 1);
        pressDelete(frame, list, "shift DELETE", "Delete Section and Merge", JOptionPane.CANCEL_OPTION);
        assert editor.tabs().equals(original) && list.getSelectedValue().section == sections.get(1);
        pressDelete(frame, list, "shift DELETE", "Delete Section and Merge", JOptionPane.OK_OPTION);
        List<Section> merged = editor.tabs().get(0).sections;
        assert merged.size() == sections.size() - 1;
        List<Link> retained = new ArrayList<>(sections.get(0).links);
        retained.addAll(sections.get(1).links);
        assert merged.get(0).links.equals(retained);
        editor.undo();
        assert editor.tabs().equals(original);

        list.setSelectedIndex(1);
        pressDelete(frame, list, "Delete 1 selected link", JOptionPane.OK_OPTION);
        assert editor.tabs().get(0).sections.get(0).links.size() == sections.get(0).links.size() - 1;
        editor.undo();
        pressDelete(frame, tabs, "Delete this tab", JOptionPane.CANCEL_OPTION);
        assert editor.tabs().equals(original);
        pressDelete(frame, tabs, "Delete this tab", JOptionPane.OK_OPTION);
        assert editor.tabs().equals(original.subList(1, original.size()));
        editor.undo();
        assert editor.tabs().equals(original) && !editor.hasPendingChanges();
    }

    /** Send the normal Delete action and script the expected confirmation response. */
    private static void pressDelete(MainWindow frame, JComponent component, String prompt, int response) {
        pressDelete(frame, component, "DELETE", prompt, response);
    }

    /** Drive the requested binding and respond only to the expected prompt. */
    private static void pressDelete(MainWindow frame, JComponent component, String shortcut, String prompt, int response) {
        boolean[] confirmed = {false};
        SwingUtilities.invokeLater(() -> {
            for (java.awt.Window window : frame.getOwnedWindows()) {
                if (!(window instanceof JDialog) || !window.isShowing()) continue;
                JOptionPane pane = child(window, JOptionPane.class);
                confirmed[0] = pane.getMessage().toString().startsWith(prompt);
                pane.setValue(response);
            }
        });
        Object key = component.getInputMap().get(KeyStroke.getKeyStroke(shortcut));
        component.getActionMap().get(key).actionPerformed(new java.awt.event.ActionEvent(component, 0, shortcut));
        assert confirmed[0];
    }

    /** Toggle one row using a synthetic modified click local to the test list. */
    private static void ctrlClickRow(JList<?> list, int index) {
        int y = list.getCellBounds(index, index).y + 2;
        for (int id : new int[]{MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED}) {
            int modifiers = MouseEvent.CTRL_DOWN_MASK;
            if (id == MouseEvent.MOUSE_PRESSED) modifiers |= MouseEvent.BUTTON1_DOWN_MASK;
            list.dispatchEvent(new MouseEvent(list, id, System.currentTimeMillis(), modifiers,
                    4, y, 1, false, MouseEvent.BUTTON1));
        }
    }

    /** Convert a monotonic start time to elapsed milliseconds for the trial report. */
    private static long elapsed(long start) {
        return (System.nanoTime() - start) / 1000000;
    }

    /** Check focus independently of list selection and notification text selection. */
    private static void paneFocus(MainWindow frame) throws Exception {
        JComponent[] views = new JComponent[2];
        SwingUtilities.invokeAndWait(() -> {
            views[0] = frame.listAt(0);
            views[1] = child(frame, JTextArea.class);
        });
        for (int index : new int[]{0, 1, 0}) {
            JComponent view = views[index];
            SwingUtilities.invokeAndWait(() -> view.requestFocusInWindow());
            boolean[] ready = {false};
            for (int attempt = 0; attempt < 100 && !ready[0]; attempt++) {
                Thread.sleep(30);
                SwingUtilities.invokeAndWait(() -> {
                    if (!view.isFocusOwner()) return;
                    for (JComponent item : views) {
                        JScrollPane pane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, item);
                        javax.swing.border.CompoundBorder border = (javax.swing.border.CompoundBorder) pane.getBorder();
                        if (item == views[1]) {
                            assert border.getInsideBorder() instanceof javax.swing.border.TitledBorder;
                        }
                        javax.swing.border.Border edge = border.getOutsideBorder();
                        assert (edge instanceof javax.swing.border.LineBorder) == (item == view);
                        assert edge.getBorderInsets(pane).equals(new java.awt.Insets(2, 2, 2, 2));
                    }
                    ready[0] = true;
                });
            }
            assert ready[0] : "Pane focus did not transfer";
        }
    }

    /** Save dialogs can return focus to the tab strip, whose Edit menu omits list actions. */
    private static void prepareListTrial(MainWindow frame) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ((JTabbedPane) ((JSplitPane) frame.getContentPane()).getTopComponent()).setSelectedIndex(0);
            frame.listAt(0).requestFocusInWindow();
        });
        for (int attempt = 0; attempt < 100; attempt++) {
            boolean[] ready = {false};
            SwingUtilities.invokeAndWait(() -> ready[0] = frame.listAt(0).isFocusOwner());
            if (ready[0]) return;
            Thread.sleep(50);
        }
        throw new AssertionError("Link list did not receive focus before the menu trial");
    }

    /** Include synchronous Swing refresh and painting, excluding human confirmation time. */
    private static void trial(MainWindow frame, SessionEditor e) {
        JTabbedPane tabs = (JTabbedPane) ((JSplitPane) frame.getContentPane()).getTopComponent();
        tabs.setSelectedIndex(0);
        JList<SessionRow> active = frame.listAt(0);
        active.setSelectedIndex(0);
        JPopupMenu edit = frame.getJMenuBar().getMenu(1).getPopupMenu();
        assert find(edit, "Run Links") == null && find(edit, "Delete Links") == null;
        JPanel bottom = (JPanel) ((JSplitPane) frame.getContentPane()).getBottomComponent();
        java.awt.BorderLayout layout = (java.awt.BorderLayout) bottom.getLayout();
        JPanel actions = (JPanel) layout.getLayoutComponent(java.awt.BorderLayout.NORTH);
        NotificationPane notifications = (NotificationPane) layout.getLayoutComponent(java.awt.BorderLayout.CENTER);
        bottom.doLayout();
        java.awt.Rectangle initialBounds = notifications.getBounds();
        JButton button = (JButton) actions.getComponent(0);
        JButton delete = (JButton) actions.getComponent(2);
        JButton sectionButton = (JButton) actions.getComponent(3);
        JButton merge = (JButton) actions.getComponent(4);
        assert sectionButton.isVisible() && sectionButton.getText().equals("Delete Section");
        assert merge.isVisible() && merge.getText().equals("Delete Section and Merge");
        assert button.getText().equals("Run Links") && !button.isEnabled();
        assert delete.getText().equals("Delete Links") && !delete.isEnabled();
        assert !button.isVisible() && !delete.isVisible();
        active.setSelectedIndex(1);
        assert !sectionButton.isVisible() && !merge.isVisible();
        assert button.getText().equals("Run Link") && button.isEnabled();
        assert delete.getText().equals("Delete Link") && delete.isEnabled();
        assert find(edit, "Run Link").isEnabled();
        assert find(edit, "Delete Link").getActionCommand().equals("Delete Selected Links");
        assert button.isVisible() && delete.isVisible();
        bottom.doLayout();
        actions.doLayout();
        java.awt.Rectangle runBounds = button.getBounds();
        java.awt.Rectangle deleteBounds = delete.getBounds();
        assert runBounds.x == actions.getInsets().left + 8;
        assert runBounds.width == deleteBounds.width;
        assert deleteBounds.x - (runBounds.x + runBounds.width) == 16;
        assert deleteBounds.width == new JButton("Delete Links").getPreferredSize().width;
        assert notifications.getBounds().equals(initialBounds);
        active.clearSelection();
        bottom.doLayout();
        assert notifications.getBounds().equals(initialBounds);
        assert !button.isEnabled() && !delete.isEnabled();
        assert !button.isVisible() && !delete.isVisible();
        active.setSelectedIndices(new int[]{1, 52});
        assert button.getText().equals("Run Links") && button.isEnabled();
        assert delete.getText().equals("Delete Links") && delete.isEnabled();
        assert find(edit, "Run Links").isEnabled() && find(edit, "Delete Links").isEnabled();
        assert button.isVisible() && delete.isVisible();
        bottom.doLayout();
        actions.doLayout();
        assert button.getBounds().equals(runBounds);
        assert delete.getBounds().equals(deleteBounds);
        assert notifications.getBounds().equals(initialBounds);
        Object key = active.getInputMap().get(KeyStroke.getKeyStroke("R"));
        assert "Run Selected Links".equals(key);
        SessionEditor.Revision before = e.revision();
        String redo = e.redoDescription();
        long start = System.nanoTime();
        active.getActionMap().get(key).actionPerformed(null);
        JTextArea messages = child(frame, JTextArea.class);
        assert messages.getText().endsWith("Running 2 selected links.");
        messages.paintImmediately(messages.getVisibleRect());
        System.out.print("progress " + elapsed(start) + " ");
        assert before == e.revision() && java.util.Objects.equals(redo, e.redoDescription());
        assert active.getSelectedIndices().length == 2;
        start = System.nanoTime();
        tabs.setSelectedIndex(1);
        tabs.paintImmediately(tabs.getBounds());
        long change = elapsed(start);
        JList<?> list = (JList<?>) ((JScrollPane) tabs.getSelectedComponent()).getViewport().getView();
        list.clearSelection();
        find(edit, "Select All").doClick(0);
        assert list.getSelectedIndices().length == list.getModel().getSize();
        list.setSelectedIndex(52);
        JMenuItem sectionAction = find(edit, "Select Links in Section");
        assert sectionAction != null : "Missing section selection, focus owner: " + frame.getFocusOwner();
        sectionAction.doClick(0);
        assert list.getSelectedIndices().length == 50 && list.getMinSelectionIndex() == 52;
        assert list.getMaxSelectionIndex() == 101;
        find(edit, "Select All").doClick(0);
        assert list.getSelectedIndices().length == list.getModel().getSize();
        SessionMenuBuilder selectionMenus = new SessionMenuBuilder(frame, tabs);
        for (int hit : new int[]{0, 52}) {
            MouseEvent click = new MouseEvent(list, MouseEvent.MOUSE_RELEASED, 1000, 0,
                    4, list.getCellBounds(hit, hit).y + 2, 1, true, MouseEvent.BUTTON3);
            JPopupMenu popup = selectionMenus.createListMenu(click, frame.listAt(1), e.tabs().get(1), true);
            find(popup, "Select Links in Section").doClick(0);
            assert list.getMinSelectionIndex() == (hit == 0 ? 1 : 52);
            assert list.getSelectedIndices().length == 50;
            find(popup, "Select All").doClick(0);
            assert list.getSelectedIndices().length == list.getModel().getSize();
        }
        assert before == e.revision();
        list.setSelectedIndex(1);
        javax.swing.Action select = list.getActionMap().get(list.getInputMap().get(KeyStroke.getKeyStroke("ctrl A")));
        select.actionPerformed(null);
        assert list.getSelectedIndices().length == 51 && list.isSelectedIndex(0);
        select.actionPerformed(null);
        assert list.getSelectedIndices().length == list.getModel().getSize();
        assert button.isVisible() && delete.isVisible();
        assert sectionButton.isVisible() && sectionButton.getText().equals("Delete Sections");
        assert merge.isVisible() && merge.getText().equals("Delete Sections and Merge");
        list.setSelectedIndex(51);
        java.awt.Rectangle header = list.getCellBounds(51, 51);
        list.dispatchEvent(new java.awt.event.MouseEvent(list, java.awt.event.MouseEvent.MOUSE_CLICKED,
                System.currentTimeMillis(), 0, 4, header.y + 2, 1, false, java.awt.event.MouseEvent.BUTTON1));
        assert list.getMinSelectionIndex() == 51 && list.getMaxSelectionIndex() == 101;
        assert list.getSelectedIndices().length == 51 && button.isVisible();
        SessionTransferHandler transfer = (SessionTransferHandler) list.getTransferHandler();
        SessionRow heading = frame.listAt(1).getModel().getElementAt(51);
        assert transfer.move(Collections.singletonList(heading), 0);
        assert list.getSelectedIndices().length == 51 && list.getMinSelectionIndex() == 0;
        assert e.tabs().get(1).sections.get(0) == heading.section;
        e.undo();
        assert list.getSelectedIndices().length == 51 && list.getMinSelectionIndex() == 51;
        frame.selectRange(frame.listAt(1).getModel().getElementAt(51), MainWindow.Range.SECTION, false);
        assert find(edit, "Delete Links").isEnabled();
        SessionMenuBuilder menus = new SessionMenuBuilder(frame, tabs);
        for (int hit : new int[]{51, 52}) {
            java.awt.event.MouseEvent click = new java.awt.event.MouseEvent(list,
                    java.awt.event.MouseEvent.MOUSE_RELEASED, 1000, 0, 4, list.getCellBounds(hit, hit).y + 2,
                    1, true, java.awt.event.MouseEvent.BUTTON3);
            JPopupMenu popup = menus.createListMenu(click, frame.listAt(1), e.tabs().get(1), true);
            assert (find(popup, "Rename Section") != null) == (hit == 51);
            assert (find(popup, "Delete Links") != null) == (hit == 52);
            assert list.getSelectedIndices().length == 51;
        }
        select.actionPerformed(null);
        assert list.getMinSelectionIndex() == 51 && list.getMaxSelectionIndex() == 101;
        assert list.getSelectedIndices().length == 51;
        select.actionPerformed(null);
        assert list.getSelectedIndices().length == list.getModel().getSize();
        assert list.getLeadSelectionIndex() == 51;
        ctrlClickRow(list, 51);
        assert list.getSelectedIndices().length == list.getModel().getSize() - 51;
        for (int i = 0; i < list.getModel().getSize(); i++) {
            assert list.isSelectedIndex(i) == (i < 51 || i > 101);
        }
        list.setSelectedIndices(new int[]{1, 52});
        ctrlClickRow(list, 51);
        assert list.isSelectedIndex(1) && list.getSelectedIndices().length == 52;
        ctrlClickRow(list, 102);
        assert list.getSelectedIndices().length == 103;
        ctrlClickRow(list, 51);
        assert list.isSelectedIndex(1) && list.getSelectedIndices().length == 52;
        for (int i = 102; i <= 152; i++) assert list.isSelectedIndex(i);
        ctrlClickRow(list, 102);
        assert list.getSelectedIndices().length == 1 && list.isSelectedIndex(1);
        list.setSelectedIndex(1);
        list.addSelectionInterval(0,0);
        assert list.getSelectedIndices().length == 1;
        list.setSelectedIndex(1);
        start = System.nanoTime();
        e.commands(1).sort("NAME");
        tabs.paintImmediately(tabs.getBounds());
        long sort = elapsed(start);
        assert ((SessionRow) list.getSelectedValue()).link.id.equals("s1-0-0");
        start = System.nanoTime();
        e.commands(1).insert(null,Collections.singletonList(link("added","New")),null);
        long insert = elapsed(start);
        Section s = e.tabs().get(1).sections.get(0);
        start = System.nanoTime();
        e.commands(1).renameLink(s,s.links.get(0),"Renamed");
        long rename = elapsed(start);
        start = System.nanoTime();
        e.commands(1).move(e.tabs().get(1).sections.get(0).links,2,null);
        long move = elapsed(start);
        start = System.nanoTime();
        List<Section> sections = e.tabs().get(1).sections;
        e.commands(1).moveSection(sections.get(2), sections.get(1));
        long sectionMove = elapsed(start);
        start = System.nanoTime();
        e.undo();
        long undo = elapsed(start);
        start = System.nanoTime();
        e.undoAll();
        long all = elapsed(start);
        tabs.setSelectedIndex(0);
        System.out.printf("switch %d sort %d insert %d rename %d move %d sectionMove %d undo %d all %d%n",
                change,sort,insert,rename,move,sectionMove,undo,all);
    }

    /** Find a nested control by type without relying on component order at a fixed depth. */
    static <T extends java.awt.Component> T child(java.awt.Container root, Class<T> type) {
        for (java.awt.Component component : root.getComponents()) {
            if (type.isInstance(component)) return type.cast(component);
            if (component instanceof java.awt.Container) {
                T result = child((java.awt.Container) component, type);
                if (result != null) return result;
            }
        }
        return null;
    }

    /** Authorize Save in the test window and time through insertion of its status text. */
    static double confirmedSaveMs(MainWindow frame) throws Exception {
        java.util.concurrent.CountDownLatch saved = new java.util.concurrent.CountDownLatch(1);
        long[] times = new long[2];
        SwingUtilities.invokeAndWait(() -> {
            JTextArea notifications = child(frame, JTextArea.class);
            notifications.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { }
                @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { }
                @Override public void insertUpdate(javax.swing.event.DocumentEvent event) {
                    if (notifications.getText().endsWith("Session saved.")) {
                        times[1] = System.nanoTime();
                        saved.countDown();
                        event.getDocument().removeDocumentListener(this);
                    }
                }
            });
            SwingUtilities.invokeLater(() -> {
                for (java.awt.Window owned : frame.getOwnedWindows()) {
                    if (owned instanceof JDialog && owned.isShowing()) {
                        JOptionPane prompt = child(owned, JOptionPane.class);
                        times[0] = System.nanoTime();
                        prompt.setValue("Save");
                        return;
                    }
                }
            });
            frame.getJMenuBar().getMenu(0).getItem(3).doClick(0);
        });
        if (!saved.await(10,java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("Save timeout");
        assert times[0] > 0 && times[1] >= times[0];
        return (times[1] - times[0]) / 1000000.0;
    }

    /** Reopen the window to verify persisted layout independently of the original Swing controls. */
    private static void layoutRestart(Path root, SessionManager manager) throws Exception {
        Path ini = root.resolve("link-manager.ini");
        Files.write(ini, Arrays.asList("[session]", "startup=" + manager.path(), "; keep this",
                "[columns]", "other=keep", "namewidth=invalid", "typewidth=-4", "showtype=bad"));
        WindowLayout defaults = StartupSettings.layout(root);
        assert defaults.nameWidth == 240 && defaults.typeWidth == 90 && defaults.showType && defaults.showTarget;
        java.util.concurrent.CountDownLatch written = new java.util.concurrent.CountDownLatch(1);
        java.awt.Rectangle desktop = new java.awt.Rectangle(0, 0, 1024, 768);
        WindowLayout disconnected = defaults.withWindow(-1800, 50, 720, 480, 220, false);
        assert WindowPlacement.fit(disconnected, desktop, desktop).equals(new java.awt.Rectangle(152, 144, 720, 480));
        java.awt.Rectangle left = new java.awt.Rectangle(-1920, 0, 1920, 1080);
        assert WindowPlacement.fit(disconnected, desktop, left).x == -1800;
        java.awt.Rectangle bounds = new java.awt.Rectangle();
        SwingUtilities.invokeAndWait(() -> {
            MainWindow window = new MainWindow(manager, linkmanager.platform.windows.SessionDialogs::bind,
                    target -> Optional.empty(), defaults, (before, after) -> {
                        StartupSettings.saveLayout(root, before, after);
                        if (!after.showType && !after.showTarget && after.divider == 220) written.countDown();
                    });
            try {
                window.setSize(720, 480);
                window.setLocationRelativeTo(null);
                window.setVisible(true);
                window.validate();
                bounds.setBounds(window.getBounds());
                ((JSplitPane) window.getContentPane()).setDividerLocation(220);
                JTabbedPane tabs = (JTabbedPane) ((JSplitPane) window.getContentPane()).getTopComponent();
                LinkHeader header = (LinkHeader) ((JScrollPane) tabs.getComponentAt(0)).getColumnHeader().getView();
                header.name.setWidth(285);
                header.type.setWidth(115);
                JMenu view = window.getJMenuBar().getMenu(2);
                view.getItem(0).doClick(0);
                view.getItem(1).doClick(0);
                assert !manager.editor().hasPendingChanges();
            } finally {
                window.dispose();
            }
        });
        assert written.await(5, java.util.concurrent.TimeUnit.SECONDS);
        assert StartupSettings.read(root).equals(manager.path());
        StartupSettings.remember(root, manager.path());
        assert Files.readAllLines(ini).containsAll(Arrays.asList("; keep this", "other=keep"));
        WindowLayout restored = StartupSettings.layout(root);
        assert restored.divider == 220;
        assert new java.awt.Rectangle(restored.x, restored.y, restored.width, restored.height).equals(bounds);
        assert restored.nameWidth == 285 && restored.typeWidth == 115;
        SwingUtilities.invokeAndWait(() -> {
            MainWindow window = new MainWindow(manager, linkmanager.platform.windows.SessionDialogs::bind,
                    target -> Optional.empty(), restored, (before, after) -> {});
            try {
                window.setVisible(true);
                assert window.getBounds().equals(bounds) : window.getBounds();
                JSplitPane split = (JSplitPane) window.getContentPane();
                assert split.getDividerLocation() == 220 : split.getDividerLocation() + " range " + split.getMinimumDividerLocation() + " to " + split.getMaximumDividerLocation();
                JMenu view = window.getJMenuBar().getMenu(2);
                assert !view.getItem(0).isSelected() && !view.getItem(1).isSelected();
                JTabbedPane tabs = (JTabbedPane) ((JSplitPane) window.getContentPane()).getTopComponent();
                LinkHeader header = (LinkHeader) ((JScrollPane) tabs.getComponentAt(0)).getColumnHeader().getView();
                assert header.getColumnModel().getColumnCount() == 1;
                view.getItem(1).doClick(0);
                view.getItem(0).doClick(0);
                assert header.name.getWidth() == 285 && header.type.getWidth() == 115;
            } finally {
                window.dispose();
            }
        });
    }

    /** Build disposable sessions and run interaction, layout and timing checks with assertions enabled. */
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("editing trials ");
        folderDrop(root);
        System.out.println("Folder enumeration passed");
        Path session = Files.write(root.resolve("test.xml"), SessionWriter.encode(fixture(20,50)));
        try (SessionManager manager = SessionServices.manager(root)) {
            manager.open(session);
            layoutRestart(root, manager);
            SessionEditor editor = manager.editor();
            MainWindow[] frame = new MainWindow[1];
            try {
                SwingUtilities.invokeAndWait(() -> {
                    frame[0] = new MainWindow(manager, linkmanager.platform.windows.SessionDialogs::bind, target -> {
                        try {
                            new java.util.concurrent.CountDownLatch(1).await();
                        } catch (InterruptedException stop) {
                            Thread.currentThread().interrupt();
                        }
                        return java.util.Optional.empty();
                    });
                    frame[0].setVisible(true);
                });
                SwingUtilities.invokeAndWait(() -> {
                    for (int i = 1; i <= 30; i++) frame[0].notifyUser("Message " + i);
                });
                SwingUtilities.invokeAndWait(() -> {
                    JTextArea area = child(frame[0], JTextArea.class);
                    JScrollPane pane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, area);
                    JScrollBar bar = pane.getVerticalScrollBar();
                    assert bar.isVisible() && bar.getValue() + bar.getVisibleAmount() == bar.getMaximum();
                    bar.setValue(0);
                    assert bar.getValue() == 0 && area.getText().startsWith("Startup session:");
                    assert area.getText().endsWith("Message 30");
                });
                paneFocus(frame[0]);
                SwingUtilities.invokeAndWait(() -> interaction(frame[0],editor));
                for (int i = 1; i <= 5; i++) {
                    String title = "Trial " + i;
                    prepareListTrial(frame[0]);
                    SwingUtilities.invokeAndWait(() -> trial(frame[0],editor));
                    long start = System.nanoTime();
                    SwingUtilities.invokeAndWait(() -> editor.commands(0).renameTab(title));
                    RecoveryLedger ledger = new RecoveryLedger(root);
                    boolean found = false;
                    while (!found && elapsed(start) < 10000) {
                        Thread.sleep(60);
                        for (RecoveryLedger.Candidate candidate : ledger.candidates()) {
                            RecoveryLedger.Image image = ledger.read(candidate);
                            if (image != null && image.revision == editor.revision().number) {
                                assert SessionReader.read(new ByteArrayInputStream(image.xml)).equals(editor.tabs());
                                found = true;
                            }
                        }
                    }
                    assert found;
                    long capture = elapsed(start);
                    long save = (long) confirmedSaveMs(frame[0]);
                    System.out.println("capture " + capture + " confirmed save " + save);
                    assert !editor.hasPendingChanges();
                }
            } finally {
                SwingUtilities.invokeAndWait(() -> frame[0].dispose());
            }
        }
        assert SessionReader.read(new ByteArrayInputStream(Files.readAllBytes(session))).get(0).name.equals("Trial 5");
        System.out.println("Editing passed");
    }
}
