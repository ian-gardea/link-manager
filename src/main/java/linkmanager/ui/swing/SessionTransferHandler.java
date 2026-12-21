package linkmanager.ui.swing;

import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.util.ArrayList;
import java.awt.datatransfer.DataFlavor;
import java.nio.file.*;
import java.util.*;
import linkmanager.application.session.SessionEditCommands;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.TransferHandler;
import linkmanager.application.session.SessionEditor;
import linkmanager.model.Link;
import linkmanager.model.Section;

/** Handles local link drags in one tab on the Swing event thread. */
final class SessionTransferHandler extends TransferHandler {
    private final JList<SessionRow> list;
    private final SessionEditor editor;
    private final int index;

    private List<SessionRow> dragged;
    private SessionEditor.Revision revision;
    private final java.util.function.Consumer<String> report;

    SessionTransferHandler(JList<SessionRow> list, SessionEditor editor, int index) {
        this(list, editor, index, ignored -> {});
    }

    SessionTransferHandler(JList<SessionRow> list, SessionEditor editor, int index, java.util.function.Consumer<String> report) {
        this.report = report;
        this.list = list;
        this.editor = editor;
        this.index = index;
    }

    @Override
    public int getSourceActions(JComponent source) {
        return MOVE;
    }

    @Override
    protected Transferable createTransferable(JComponent source) {
        List<SessionRow> selection = list.getSelectedValuesList();
        if (selection.isEmpty() || selection.size() > 1 && selection.stream().anyMatch(row -> row.link == null)) {
            return null;
        }
        revision = editor.revision();
        dragged = selection;
        return new StringSelection("");
    }

    @Override
    protected void exportDone(JComponent source, Transferable data, int action) {
        dragged = null;
    }

    @Override
    public boolean canImport(TransferSupport support) {
        if (!list.isEnabled() || !support.isDrop() || support.getComponent() != list) return false;
        if (support.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) return true;
        return dragged != null && editor.revision() == revision && (dragged.get(0).link == null
                || ((JList.DropLocation) support.getDropLocation()).getIndex() > 0);
    }

    /** Enumerate immediate regular files on a worker, never following directory links. */
    static List<Link> enumerate(Path folder) throws java.io.IOException {
        List<Link> links = new ArrayList<>();
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(folder)) {
            for (Path path : entries) {
                if (Files.readAttributes(path, java.nio.file.attribute.BasicFileAttributes.class,
                        LinkOption.NOFOLLOW_LINKS).isRegularFile()) {
                    links.add(new Link(UUID.randomUUID().toString(), path.getFileName().toString(), "PATH",
                            path.toAbsolutePath().toString(), Collections.emptyList(), null));
                }
            }
        }
        links.sort(Comparator.comparing((Link l) -> l.name, String.CASE_INSENSITIVE_ORDER).thenComparing(l -> l.name));
        return links;
    }

    @Override public boolean importData(TransferSupport support) {
        if (!canImport(support)) return false;
        int gap = ((JList.DropLocation) support.getDropLocation()).getIndex();
        if (dragged != null) return move(dragged, gap);
        try {
            List<?> files = (List<?>) support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
            if (files.size() != 1) {
                report.accept("Drop one folder at a time.");
                return false;
            }
            Path folder = ((java.io.File) files.get(0)).toPath();
            SessionEditCommands edits = editor.commands(index);
            Object anchor = gap <= 0 ? null : list.getModel().getElementAt(gap - 1).item();
            new javax.swing.SwingWorker<List<Link>, Void>() {
                @Override protected List<Link> doInBackground() throws Exception {
                    return enumerate(folder);
                }

                @Override protected void done() {
                    if (!list.isShowing() || !list.isEnabled()) {
                        report.accept("Folder import canceled because the destination changed.");
                        return;
                    }
                    try {
                        List<Link> links = get();
                        String title = folder.getFileName() == null ? null : folder.getFileName().toString();
                        report.accept(links.isEmpty() ? "No immediate files found."
                                : edits.insert(anchor, links, title) ? "Imported " + links.size() + " files."
                                : "Session changed. Drop the folder again.");
                    } catch (Exception error) {
                        report.accept("Cannot import " + folder + " - " + error.getMessage());
                    }
                }
            }.execute();
            return true;
        } catch (Exception error) {
            report.accept("Drop one folder. " + error.getMessage());
            return false;
        }
    }

    /** Inserts before the given original row, using the preceding header to resolve membership.
     * Returns false for a no-op. Selected links keep their visible relative order.
     */
    boolean move(List<SessionRow> selection, int gap) {
        if (selection.isEmpty() || gap < 0 || gap > list.getModel().getSize()) return false;
        if (selection.size() == 1 && selection.get(0).link == null) {
            SessionRow header = selection.get(0);
            if (gap < list.getModel().getSize() && list.getModel().getElementAt(gap) == header) return false;
            return editor.commands(index).boundary(header.section,
                    gap == 0 ? null : list.getModel().getElementAt(gap - 1).item(), gap == 0);
        }
        if (gap == 0) return false;
        SessionRow previous = list.getModel().getElementAt(gap - 1);
        Section destination = previous.section;

        List<Link> moving = new ArrayList<>();
        for (SessionRow row : selection) {
            moving.add(row.link);
        }
        if (!editor.commands(index).moveLinks(moving, destination, previous.link)) {
            return false;
        }
        list.setValueIsAdjusting(true);
        Set<Link> selected = Collections.newSetFromMap(new IdentityHashMap<>());
        selected.addAll(moving);
        for (int i = 0; i < list.getModel().getSize(); i++) {
            if (selected.contains(list.getModel().getElementAt(i).link)) {
                list.addSelectionInterval(i, i);
            }
        }
        list.setValueIsAdjusting(false);
        return true;
    }
}
