package linkmanager.ui.swing;

import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.util.ArrayList;
import java.awt.datatransfer.DataFlavor;
import java.nio.file.*;
import java.util.*;
import linkmanager.application.session.SessionEditCommands;
import linkmanager.application.launch.WindowsCommandLine;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.TransferHandler;
import linkmanager.application.session.SessionEditor;
import linkmanager.model.Link;
import linkmanager.model.target.LinkTarget;
import linkmanager.model.Section;

/** Handles local section and link drags in one tab on the Swing event thread. */
final class SessionTransferHandler extends TransferHandler {
    private static final long serialVersionUID = 3891833775389519044L;

    private final JList<SessionRow> list;
    private final SessionEditor editor;
    private final int index;

    private List<SessionRow> dragged;
    private SessionRow pressed;
    /** Record the drag's source revision so a changed projection cannot reuse stale indices. */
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
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mousePressed(java.awt.event.MouseEvent event) {
                int hit = list.locationToIndex(event.getPoint());
                pressed = hit >= 0 && list.getCellBounds(hit, hit).contains(event.getPoint())
                        ? list.getModel().getElementAt(hit) : null;
            }
        });
    }

    @Override
    public int getSourceActions(JComponent source) {
        return MOVE;
    }

    /** Capture selected rows and their revision together at drag start. */
    @Override
    protected Transferable createTransferable(JComponent source) {
        List<SessionRow> selection = list.getSelectedValuesList();
        if (selection.isEmpty()) return null;
        if (selection.stream().anyMatch(row -> row.link == null)) {
            SessionRow heading = selection.get(0);
            // A heading click also selects its links. Only the heading starts a section drag.
            if (heading.link != null || (pressed != null && pressed != heading)
                    || selection.stream().anyMatch(row -> row.section != heading.section)) return null;
            selection = Collections.singletonList(heading);
        }
        revision = editor.revision();
        dragged = selection;
        return new StringSelection("");
    }

    /** Clear local drag state after either cancellation or completion. */
    @Override
    protected void exportDone(JComponent source, Transferable data, int action) {
        dragged = null;
    }

    /** Reject stale internal moves and require external sources to support copy or link semantics. */
    @Override
    public boolean canImport(TransferSupport support) {
        if (!list.isEnabled() || !support.isDrop() || support.getComponent() != list) return false;
        if (dragged != null) {
            int gap = ((JList.DropLocation) support.getDropLocation()).getIndex();
            SessionRow first = dragged.get(0);
            return editor.revision() == revision && (first.link == null
                    ? acceptsSection(first.section, gap) : gap > 0);
        }
        if (!support.isDataFlavorSupported(DataFlavor.javaFileListFlavor)
                && !support.isDataFlavorSupported(DataFlavor.stringFlavor)) return false;
        int actions = support.getSourceDropActions();
        if ((actions & COPY) != 0) support.setDropAction(COPY);
        else if ((actions & LINK) != 0) support.setDropAction(LINK);
        else return false;
        return true;
    }

    /** Interpret each nonblank line as a separate target in input order. */
    static List<Link> textLinks(String text) {
        List<Link> links = new ArrayList<>();
        for (String line : text.split("\\R")) {
            String value = line.trim();
            if (value.isEmpty()) continue;
            LinkTarget target = WindowsCommandLine.inferTarget(value, null);
            links.add(droppedLink(target));
        }
        return links;
    }

    /** Give imported targets independent identities even when their text matches. */
    private static Link droppedLink(LinkTarget target) {
        String name = LinkNames.suggest(target.kind, target.value);
        return new Link(UUID.randomUUID().toString(), name, target);
    }

    /** Convert one filesystem item into a link without opening it. */
    private static Link fileLink(Path path) {
        String value = path.toAbsolutePath().toString();
        return droppedLink(LinkTarget.of(LinkTarget.infer(value).name(), value, Collections.emptyList(), null));
    }

    /** Enumerate immediate regular files on a worker, never following directory links. */
    static List<Link> enumerate(Path folder) throws java.io.IOException {
        List<Link> links = new ArrayList<>();
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(folder)) {
            for (Path path : entries) {
                if (Files.readAttributes(path, java.nio.file.attribute.BasicFileAttributes.class,
                        LinkOption.NOFOLLOW_LINKS).isRegularFile()) {
                    links.add(fileLink(path));
                }
            }
        }
        links.sort(Comparator.comparing((Link l) -> l.name, String.CASE_INSENSITIVE_ORDER).thenComparing(l -> l.name));
        return links;
    }

    /** Route internal moves and text immediately. File drops return before asynchronous enumeration finishes. */
    @Override public boolean importData(TransferSupport support) {
        if (!canImport(support)) return false;
        int gap = ((JList.DropLocation) support.getDropLocation()).getIndex();
        if (dragged != null) return move(dragged, gap);
        try {
            // Capture the destination before starting I/O. The command checks its revision again on insertion.
            SessionEditCommands edits = editor.commands(index);
            Object anchor = gap <= 0 ? null : list.getModel().getElementAt(gap - 1).item();
            if (!support.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                String text = (String) support.getTransferable().getTransferData(DataFlavor.stringFlavor);
                return edits.insert(anchor, textLinks(text), null);
            }
            List<?> files = (List<?>) support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
            if (files.isEmpty()) return false;
            new javax.swing.SwingWorker<List<Link>, Void>() {
                private String title;

                @Override protected List<Link> doInBackground() throws Exception {
                    List<Link> links = new ArrayList<>();
                    for (Object file : files) {
                        Path path = ((java.io.File) file).toPath();
                        if (Files.isDirectory(path)) {
                            if (files.size() != 1) throw new java.io.IOException("Drop one folder at a time.");
                            if (path.getFileName() != null) title = path.getFileName().toString();
                            return enumerate(path);
                        }
                        links.add(fileLink(path));
                    }
                    return links;
                }

                @Override protected void done() {
                    // A completed scan may belong to a tab that has since closed or been disabled.
                    if (!list.isShowing() || !list.isEnabled()) {
                        report.accept("Import canceled because the destination changed.");
                        return;
                    }
                    try {
                        List<Link> links = get();
                        if (links.isEmpty()) report.accept("No immediate files found.");
                        else if (!edits.insert(anchor, links, title)) report.accept("Session changed. Drop the files again.");
                    } catch (Exception error) {
                        report.accept("Cannot import files - " + error.getMessage());
                    }
                }
            }.execute();
            return true;
        } catch (Exception error) {
            report.accept("Cannot import links - " + error.getMessage());
            return false;
        }
    }

    /** Only show the insertion line at a boundary that would change section order. */
    private boolean acceptsSection(Section source, int gap) {
        javax.swing.ListModel<SessionRow> rows = list.getModel();
        if (gap < 0 || gap > rows.getSize()) return false;
        if (gap < rows.getSize()) {
            SessionRow next = rows.getElementAt(gap);
            if (next.link != null || next.section == source) return false;
        }
        return gap == 0 || rows.getElementAt(gap - 1).section != source;
    }

    /** Inserts before the given original row, using the preceding header to resolve membership.
     * Returns false for a no-op. Selected links keep their visible relative order.
     */
    boolean move(List<SessionRow> selection, int gap) {
        if (selection.isEmpty() || gap < 0 || gap > list.getModel().getSize()) return false;
        if (selection.size() == 1 && selection.get(0).link == null) {
            Section source = selection.get(0).section;
            if (!acceptsSection(source, gap)) return false;
            Section before = gap == list.getModel().getSize() ? null : list.getModel().getElementAt(gap).section;
            return editor.commands(index).moveSection(source, before);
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
