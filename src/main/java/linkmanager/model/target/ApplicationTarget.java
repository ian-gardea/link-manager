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
    public String displayText() {
        return format(value, arguments);
    }

    /** Render an executable and literal arguments for editing, preserving empty values and quote boundaries. */
    public static String format(String executable, List<String> arguments) {
        StringBuilder line = new StringBuilder(quote(executable));
        for (String argument : arguments) line.append(' ').append(quote(argument));
        return line.toString();
    }

    /** Encode one literal argument using the Windows C runtime backslash rules. */
    public static String quote(String argument) {
        StringBuilder text = new StringBuilder("\"");
        int slashes = 0;
        for (char c : argument.toCharArray()) {
            if (c == '\\') {
                slashes++;
                continue;
            }
            // Double each literal backslash and add one escape for the embedded quote.
            if (c == '"') slashes = slashes * 2 + 1;
            while (slashes-- > 0) text.append('\\');
            slashes = 0;
            text.append(c);
        }
        // A trailing backslash must survive without escaping the closing delimiter.
        for (int i = 0; i < 2 * slashes; i++) text.append('\\');
        return text.append('"').toString();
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
