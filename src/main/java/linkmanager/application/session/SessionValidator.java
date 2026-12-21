package linkmanager.application.session;

import linkmanager.model.Link;

/** Validates user input without accessing link targets. */
public final class SessionValidator {
    private SessionValidator() {}

    /** Reject characters that cannot survive XML 1.0 serialization. */
    public static String literal(String value) {
        if (value.codePoints().anyMatch(c -> c < 32 && c != 9 && c != 10 && c != 13
                || c >= 0xd800 && c <= 0xdfff || c == 65534 || c == 65535)) {
            throw new IllegalArgumentException("Remove invalid XML characters.");
        }
        return value;
    }

    /** Preserve all nonblank display text verbatim. */
    public static String name(String value) {
        if (value.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c))) {
            throw new IllegalArgumentException("Enter a nonblank name or target.");
        }
        return literal(value);
    }

    /** Check syntax only, without resolving or probing the destination. */
    public static Link validate(Link link) {
        name(link.name);
        String target = name(link.target);
        if (!"APP".equals(link.targetType) && (!link.arguments.isEmpty() || link.workingDirectory != null)) {
            throw new IllegalArgumentException("Only applications have arguments and a working directory.");
        }
        switch (link.targetType) {
            case "WEB":
                java.net.URI uri = java.net.URI.create(target);
                if (uri.getHost() == null || !("http".equalsIgnoreCase(uri.getScheme())
                        || "https".equalsIgnoreCase(uri.getScheme())) || uri.getPort() > 65535) {
                    throw new IllegalArgumentException("Enter an HTTP or HTTPS address with a host.");
                }
                break;
            case "APP":
                link.arguments.forEach(SessionValidator::literal);
                if (link.workingDirectory != null) java.nio.file.Paths.get(name(link.workingDirectory));
                java.nio.file.Paths.get(target);
                break;
            case "PATH": java.nio.file.Paths.get(target); break;
            case "CMD": break;
            default: throw new IllegalArgumentException("Unknown target type.");
        }
        return link;
    }
}
