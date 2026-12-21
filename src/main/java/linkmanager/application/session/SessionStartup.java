package linkmanager.application.session;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import linkmanager.storage.ledger.RecoveryLedger;
import linkmanager.storage.recovery.RecoveryOwner;
import linkmanager.storage.session.LegacySessionV1;
import linkmanager.storage.session.SessionDestination;
import linkmanager.storage.session.SessionStore;
import linkmanager.storage.settings.StartupSettings;

/** Serialized startup on the main worker. No dialogs run while a SQLite transaction is held. */
public final class SessionStartup {
    private final Path program;
    private final Prompts prompts;
    private final SessionDestination destination;

    private SessionStartup(Path program, Prompts prompts) {
        this.program = program;
        this.prompts = prompts;
        destination = new SessionDestination(program);
    }

    /** Null cancels a picker. Closing a recovery prompt must never imply discard. */
    public interface Prompts {
        int CREATE = 0, IMPORT = 1, CANCEL = 2;
        int RECOVER = 0, DECLINE = 1;
        int missingDefault(Path path);
        boolean openExisting(String error);
        Path choose() throws IOException;
        int recovery(String source, long published);
        Path saveAs(boolean conversion) throws IOException;
        boolean overwrite(Path selected);
        /** Require specific authorization before overwriting the live editor's file. */
        default boolean replaceActive(Path selected) { return false; }
        boolean convert(Path source);
        void skipped(List<String> entries);
        void error(String message);
    }

    /** Return a fully owned session or null if the user aborts. */
    public static SessionManager start(Path program, Prompts prompts) throws IOException {
        return new SessionStartup(program, prompts).run();
    }

    private SessionManager run() throws IOException {
        Path selected = program.resolve("session.xml");
        String problem = null;
        boolean local = false;
        try {
            Path custom = StartupSettings.customPath(program);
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
        SessionStore source = create ? new SessionStore(program, path, true) : SessionStore.reserve(program, path);
        SessionManager manager = new SessionManager(program);
        try {
            if (configured) {
                try (RecoveryOwner.Claim claim = RecoveryOwner.claimNext(program)) {
                    if (claim != null) {
                        RecoveryLedger.Image image = claim.image;
                        while (true) {
                            destination.reconcile(source, image.id);
                            int answer = prompts.recovery(image.source, image.published);
                            if (answer == Prompts.DECLINE) {
                                new RecoveryLedger(program).decline(image);
                                claim.retired();
                                break;
                            }
                            if (answer != Prompts.RECOVER) {
                                return null;
                            }
                            Path selected = null;
                            SessionStore recovered;
                            try {
                                selected = prompts.saveAs(false);
                                if (selected == null) {
                                    continue;
                                }
                                recovered = destination.write(source, selected, image.xml, image.id, prompts::overwrite);
                            } catch (IOException failure) {
                                prompts.error((selected == null ? "" : selected + "\n") + failure.getMessage());
                                continue;
                            }
                            if (recovered != null) {
                                claim.retired();
                                adoptDestination(manager, source, recovered, selected);
                                return manager;
                            }
                        }
                    }
                }
            }
            LegacySessionV1 legacy = source.inspect();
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
    static boolean convert(Path program, Prompts prompts, SessionManager manager, SessionStore source,
            Path path, LegacySessionV1 legacy) throws IOException {
        return new SessionStartup(program, prompts).convert(manager, source, path, legacy, true);
    }

    private boolean convert(SessionManager manager, SessionStore source, Path path, LegacySessionV1 legacy,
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
            SessionStore converted;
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
                converted = destination.write(source, selected, xml, null, prompts::overwrite);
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
    private void adoptDestination(SessionManager manager, SessionStore source, SessionStore target,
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
