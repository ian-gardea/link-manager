package linkmanager.application.session;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import linkmanager.application.port.RecoveryService;
import linkmanager.application.port.SessionStorage.Session;
import linkmanager.application.port.SessionStorage;
import linkmanager.application.port.SettingsStore;

/** Serialized startup on the main worker. No dialogs run while a SQLite transaction is held. */
public final class SessionStartup {
    private final SessionStorage storage;
    private final RecoveryService recovery;
    private final Prompts prompts;

    private SessionStartup(SessionStorage storage, RecoveryService recovery, Prompts prompts) {
        this.storage = storage;
        this.recovery = recovery;
        this.prompts = prompts;
    }

    /** Null cancels a picker. Closing a recovery prompt must never imply discard. */
    public interface Prompts {
        int CREATE = 0, IMPORT = 1, CANCEL = 2;
        int RECOVER = 0, DECLINE = 1;
        /** Ask how to proceed when the portable default does not exist. */
        int missingDefault(Path path);
        /** Ask whether to choose another session after a failed open. */
        boolean openExisting(String error);
        /** Request an existing session path, allowing the user to cancel selection. */
        Path choose() throws IOException;
        /** Return the user's decision for the claimed recovery image. */
        int recovery(String source, long published);
        /** Choose a destination for conversion or recovery without writing it. */
        Path saveAs(boolean conversion) throws IOException;
        /** Confirm replacement of an existing destination. */
        boolean overwrite(Path selected);
        /** Require specific authorization before overwriting the live editor's file. */
        default boolean replaceActive(Path selected) { return false; }
        /** Request consent before interpreting legacy data as a new session. */
        boolean convert(Path source);
        /** Show entries omitted during conversion so the user can review the result. */
        void skipped(List<String> entries);
        /** Present a failed attempt before the next choice. */
        void error(String message);
    }

    /**
     * Select the configured session on a worker. Return an owned manager or null on cancel.
     * Both services must use the same program directory and transaction ledger.
     */
    public static SessionManager start(Path defaultPath, SettingsStore settings, SessionStorage storage,
            RecoveryService recovery, Prompts prompts) throws IOException {
        return new SessionStartup(storage, recovery, prompts).run(defaultPath, settings);
    }

    /** Resolve startup choices and retries. Cancellation returns without an active manager. */
    private SessionManager run(Path selected, SettingsStore settings) throws IOException {
        String problem = null;
        boolean local = false;
        try {
            Path custom = settings.customPath();
            local = custom == null;
            if (!local) {
                selected = custom;
            }
            return select(selected, true, false);
        } catch (NoSuchFileException missing) {
            if (!local || !selected.toString().equalsIgnoreCase(missing.getFile())) {
                problem = selected + "\n" + missing.getMessage();
            }
        } catch (IOException failure) {
            problem = selected + "\n" + failure.getMessage();
        }

        while (true) {
            if (problem == null) {
                int action = prompts.missingDefault(selected);
                if (action == Prompts.CREATE) {
                    try {
                        try {
                            return select(selected, true, true);
                        } catch (FileAlreadyExistsException appeared) {
                            return select(selected, true, false);
                        }
                    } catch (IOException failure) {
                        problem = selected + "\n" + failure.getMessage();
                        continue;
                    }
                }
                if (action != Prompts.IMPORT) {
                    return null;
                }
            } else if (!prompts.openExisting(problem)) {
                return null;
            }
            Path choice = null;
            try {
                choice = prompts.choose();
                if (choice != null) {
                    SessionManager result = select(choice, false, false);
                    if (result != null) {
                        return result;
                    }
                }
            } catch (IOException failure) {
                String message = (choice == null ? "" : choice + "\n") + failure.getMessage();
                if (problem == null) {
                    prompts.error(message);
                } else {
                    problem = message;
                }
            }
        }
    }

    /** Alternatives never bypass a failed configured ownership check to reach recovery. */
    private SessionManager select(Path path, boolean configured, boolean create) throws IOException {
        Session source = create ? storage.open(path, true) : storage.reserve(path);
        SessionManager manager = new SessionManager(storage, recovery);
        try {
            if (configured) {
                // Keep the lease across retries so a second instance cannot offer the same image.
                try (RecoveryService.Claim claim = recovery.claimNext()) {
                    if (claim != null) {
                        while (true) {
                            // Resolve any interrupted destination write before asking for another decision.
                            storage.reconcile(source, claim.id());
                            int answer = prompts.recovery(claim.source(), claim.published());
                            if (answer == Prompts.DECLINE) {
                                claim.decline();
                                break;
                            }
                            if (answer != Prompts.RECOVER) {
                                return null;
                            }
                            Path selected = null;
                            Session recovered;
                            try {
                                selected = prompts.saveAs(false);
                                if (selected == null) {
                                    continue;
                                }
                                recovered = storage.write(source, selected, claim.xml(), claim.id(), prompts::overwrite);
                            } catch (IOException failure) {
                                prompts.error((selected == null ? "" : selected + "\n") + failure.getMessage());
                                continue;
                            }
                            if (recovered != null) {
                                // The write consumed the capture durably. Adoption can now fail without offering it twice.
                                claim.retired();
                                adoptDestination(manager, source, recovered, selected);
                                return manager;
                            }
                        }
                    }
                }
            }
            // Only decode the source after recovery has had a chance to replace damaged XML.
            SessionStorage.Legacy legacy = source.inspect();
            if (legacy == null) {
                manager.adopt(path, source, !configured);
                return manager;
            }
            return convert(manager, source, path, legacy, false) ? manager : null;
        } catch (IOException | RuntimeException | Error failure) {
            try {
                manager.close();
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        } finally {
            if (!manager.owns(source)) {
                try {
                    source.close();
                } catch (IOException failure) {
                    if (manager.editor() == null) {
                        throw failure;
                    }
                    prompts.error("Session opened. Previous handle cleanup failed. " + failure.getMessage());
                }
            }
        }
    }

    /** Runtime Open shares conversion prompts and validation without startup recovery. */
    static boolean convert(SessionStorage storage, RecoveryService recovery, Prompts prompts,
            SessionManager manager, Session source,
            Path path, SessionStorage.Legacy legacy) throws IOException {
        return new SessionStartup(storage, recovery, prompts).convert(manager, source, path, legacy, true);
    }

    /** Convert once after consent and reuse the resulting bytes across destination retries. */
    private boolean convert(SessionManager manager, Session source, Path path, SessionStorage.Legacy legacy,
            boolean running) throws IOException {
        if (!prompts.convert(path)) {
            return false;
        }
        List<String> skipped = new ArrayList<>();
        byte[] xml = legacy.convert(skipped);
        while (true) {
            Path selected = prompts.saveAs(true);
            if (selected == null) {
                return false;
            }
            Session converted;
            try {
                if (running) {
                    if (source.owns(selected)) {
                        throw new IOException("Choose a separate file to preserve the legacy session.");
                    }
                    if (!manager.create(selected, xml, prompts)) {
                        return false;
                    }
                    if (!skipped.isEmpty()) {
                        prompts.skipped(skipped);
                    }
                    return true;
                }
                converted = storage.write(source, selected, xml, null, prompts::overwrite);
            } catch (IOException failure) {
                if (running) {
                    throw new IOException(selected + "\n" + failure.getMessage(), failure);
                }
                prompts.error(selected + "\n" + failure.getMessage());
                continue;
            }
            if (converted != null) {
                adoptDestination(manager, source, converted, selected);
                if (!skipped.isEmpty()) {
                    prompts.skipped(skipped);
                }
                return true;
            }
        }
    }

    /** The Save As decision already made the path effective. Never overwrite a later INI patch. */
    private void adoptDestination(SessionManager manager, Session source, Session target,
            Path selected) throws IOException {
        try {
            manager.adopt(selected, target, false);
        } finally {
            if (target != source && !manager.owns(target)) {
                target.close();
            }
        }
    }
}
