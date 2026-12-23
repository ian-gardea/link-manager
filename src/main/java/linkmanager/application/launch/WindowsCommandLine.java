package linkmanager.application.launch;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import linkmanager.model.target.ApplicationTarget;
import linkmanager.model.target.LinkTarget;
import linkmanager.model.target.PathTarget;
import linkmanager.model.target.WebTarget;

/** Windows command lines shared by the editor and the direct process launcher. */
public final class WindowsCommandLine {
    private static final Pattern EXE = Pattern.compile("(?i)\\.exe(?=[ \\t]|$)");

    private WindowsCommandLine() {}

    /** Interpret a single text target without treating arbitrary text as a shell command. */
    public static LinkTarget inferTarget(String text, ApplicationTarget previous) {
        if (LinkTarget.infer(text) == LinkTarget.Kind.WEB) return new WebTarget(text);
        if (text.trim().isEmpty()) return new PathTarget(text);
        ApplicationTarget parsed = parse(text, previous == null ? null : previous.workingDirectory);
        if (LinkTarget.infer(parsed.value) == LinkTarget.Kind.APP
                || (previous != null && previous.value.equals(parsed.value))) return parsed;
        if (text.trim().startsWith("\"") && parsed.arguments.isEmpty()) {
            return LinkTarget.infer(parsed.value) == LinkTarget.Kind.WEB
                    ? new WebTarget(parsed.value) : new PathTarget(parsed.value);
        }
        return new PathTarget(text);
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

    /** Accept pasted unquoted executable paths with spaces as well as formatted lines. */
    public static ApplicationTarget parse(String text, String directory) {
        String line = text.trim();
        List<String> words = new ArrayList<>();
        Matcher exe = EXE.matcher(line);
        int index = 0;
        if (!line.startsWith("\"") && exe.find() && line.substring(0, exe.end()).indexOf('"') < 0) {
            index = exe.end();
            words.add(line.substring(0, index));
        }
        StringBuilder word = new StringBuilder();
        boolean quoted = false;
        // Empty quotes start a real argument even when the buffer has no characters.
        boolean started = false;
        while (index < line.length()) {
            char c = line.charAt(index++);
            if (!quoted && (c == ' ' || c == '\t')) {
                if (started) words.add(word.toString());
                started = false;
                word.setLength(0);
                continue;
            }
            started = true;
            if (c != '"') {
                word.append(c);
                continue;
            }
            // Only backslashes directly before a quote participate in escaping.
            int slashes = 0;
            for (int i = word.length() - 1; i >= 0 && word.charAt(i) == '\\'; i--) slashes++;
            word.setLength(word.length() - (slashes + 1) / 2);
            if (slashes % 2 == 1) word.append('"');
            else if (quoted && index < line.length() && line.charAt(index) == '"') {
                word.append('"');
                index++;
            } else quoted = !quoted;
        }
        if (quoted) throw new IllegalArgumentException("Close the double quote in the application command line.");
        if (started) words.add(word.toString());
        if (words.isEmpty()) throw new IllegalArgumentException("Enter an executable.");
        return new ApplicationTarget(words.remove(0), words, directory);
    }
}
