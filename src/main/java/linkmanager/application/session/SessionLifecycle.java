package linkmanager.application.session;

import java.io.IOException;
import java.nio.file.Path;
import linkmanager.application.port.OperationEvents;

/** Serialized File requests. Freeze a revision on the UI thread before asking for authorization. */
public final class SessionLifecycle {
    /** File operations that share the pending-change decision and ownership checks. */
    public enum Action { NEW, OPEN, SAVE, EXIT }
    /** CLEAN needs no prompt. CANCEL stops the operation before authorizing any change. */
    public enum Decision { SAVE, DISCARD, CANCEL, CLEAN }

    private SessionLifecycle() { }

    /** Execute once off the UI thread. False means canceled. A completed save survives a later failure.
     * Gate editing for transitions and serialize all calls for this manager. */
    public static boolean run(SessionManager manager, Action action, SessionEditor.Revision revision,
            Decision decision, SessionStartup.Prompts prompts, OperationEvents status) throws IOException {
        if (decision == Decision.CANCEL) {
            return false;
        }
        SessionEditor editor = manager.editor();
        if (!editor.revision().generation.equals(revision.generation)
                || (action != Action.SAVE && (editor.revision() != revision
                || (decision == Decision.CLEAN && editor.hasPendingChanges())))) {
            throw new IOException("Session changed. Try the command again.");
        }
        if (decision == Decision.SAVE) {
            status.publish("Saving " + manager.path());
            editor.save(revision);
            status.publish("Session saved.");
            if (manager.saveWarning() != null) {
                prompts.error(manager.saveWarning());
            }
        }
        if (action == Action.SAVE) {
            if (decision == Decision.CLEAN) {
                status.publish("No changes to save.");
            }
            return decision != Decision.DISCARD;
        }
        if (action == Action.EXIT) {
            manager.close();
            return true;
        }
        boolean create = action == Action.NEW;
        Path selected = create ? prompts.saveAs(false) : prompts.choose();
        if (selected == null) {
            return false;
        }
        status.publish((create ? "Creating " : "Opening ") + selected);
        try {
            return create ? manager.create(selected, null, prompts) : manager.open(selected, prompts);
        } catch (IOException failure) {
            throw new IOException(selected + "\n" + failure.getMessage(), failure);
        }
    }
}
