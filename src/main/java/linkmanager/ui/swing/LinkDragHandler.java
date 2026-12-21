package linkmanager.ui.swing;

import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.TransferHandler;
import linkmanager.application.session.SessionEditor;
import linkmanager.model.Link;
import linkmanager.model.Section;

/** Handles local link drags in one tab on the Swing event thread. */
final class LinkDragHandler extends TransferHandler {
    private final JList<SessionRow> list;
    private final SessionEditor editor;
    private final int index;

    private List<SessionRow> dragged;

    LinkDragHandler(JList<SessionRow> list, SessionEditor editor, int index) {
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
        if (selection.isEmpty() || selection.stream().anyMatch(row -> row.link == null)) {
            return null;
        }
        dragged = selection;
        return new StringSelection("");
    }

    @Override
    protected void exportDone(JComponent source, Transferable data, int action) {
        dragged = null;
    }

    @Override
    public boolean canImport(TransferSupport support) {
        return list.isEnabled() && dragged != null && support.isDrop() && support.getComponent() == list
                && ((JList.DropLocation) support.getDropLocation()).getIndex() > 0;
    }

    @Override
    public boolean importData(TransferSupport support) {
        return canImport(support) && move(dragged, ((JList.DropLocation) support.getDropLocation()).getIndex());
    }

    /** Inserts before the given original row, using the preceding header to resolve membership.
     * Returns false for a no-op. Selected links keep their visible relative order.
     */
    boolean move(List<SessionRow> selection, int gap) {
        SessionRow previous = list.getModel().getElementAt(gap - 1);
        Section destination = previous.section;

        List<Link> moving = new ArrayList<>();
        for (SessionRow row : selection) {
            moving.add(row.link);
        }
        if (!editor.moveLinks(index, moving, destination, previous.link)) {
            return false;
        }
        for (int i = 0; i < list.getModel().getSize(); i++) {
            if (moving.contains(list.getModel().getElementAt(i).link)) {
                list.addSelectionInterval(i, i);
            }
        }
        return true;
    }
}
