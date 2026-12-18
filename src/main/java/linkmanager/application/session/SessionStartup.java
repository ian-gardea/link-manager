package linkmanager.application.session;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import linkmanager.storage.settings.StartupSettings;

/** Runs startup on a worker. Prompt implementations marshal interaction to the UI thread. */
public final class SessionStartup {
    private SessionStartup() {
    }

    /** A null selection cancels the picker and returns to the previous prompt. */
    public interface Prompts {
        int CREATE = 0, IMPORT = 1, CANCEL = 2;
        int missingDefault(Path path);
        boolean openExisting(String error);
        Path choose();
    }

    /** Return an owned session or null for Cancel. Never create a custom or browsed file. */
    public static SessionManager start(Path program, Prompts prompts) throws IOException {
        SessionManager manager = new SessionManager(program);
        Path custom = StartupSettings.customPath(program);
        Path selected = custom == null ? program.resolve("session.xml") : custom;
        String problem = null;
        try {
            manager.activate(selected, false, false);
            return manager;
        } catch (NoSuchFileException missing) {
            if (custom != null) {
                problem = missing.getMessage();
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
                            manager.activate(selected, true, false);
                        } catch (FileAlreadyExistsException appeared) {
                            manager.activate(selected, false, false);
                        }
                        return manager;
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
            Path choice = prompts.choose();
            if (choice != null) {
                try {
                    manager.open(choice);
                    return manager;
                } catch (IOException failure) {
                    problem = choice + "\n" + failure.getMessage();
                }
            }
        }
    }
}
