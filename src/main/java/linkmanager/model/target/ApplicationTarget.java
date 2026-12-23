package linkmanager.model.target;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Executable with ordered literal arguments and a nullable working directory. */
public final class ApplicationTarget extends LinkTarget {
    /** Literal argument boundaries survive editing, serialization and process creation. */
    public final List<String> arguments;
    /** Optional process directory, independent of the executable's location. */
    public final String workingDirectory;

    /** Snapshot argument boundaries, including empty arguments. */
    public ApplicationTarget(String executable, List<String> arguments, String directory) {
        super(Kind.APP, executable);
        this.arguments = Collections.unmodifiableList(new ArrayList<>(arguments));
        this.workingDirectory = directory;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof ApplicationTarget) || !super.equals(other)) return false;
        ApplicationTarget app = (ApplicationTarget) other;
        return arguments.equals(app.arguments) && Objects.equals(workingDirectory, app.workingDirectory);
    }

    @Override
    public int hashCode() {
        return Objects.hash(super.hashCode(), arguments, workingDirectory);
    }
}
