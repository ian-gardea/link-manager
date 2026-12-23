package linkmanager.application.session;

import linkmanager.model.Link;
import linkmanager.model.target.ApplicationTarget;
import linkmanager.model.target.LinkTarget;
import linkmanager.model.target.WebTarget;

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
        validateTarget(link.target);
        return link;
    }

    /** Check target syntax without launching it. Invalid addresses or paths raise IllegalArgumentException. */
    public static void validateTarget(LinkTarget value) {
        String target = name(value.value);
        switch (value.kind) {
            case WEB:
                java.net.URI uri = java.net.URI.create(WebTarget.address(target));
                if (uri.getHost() == null || !("http".equalsIgnoreCase(uri.getScheme())
                        || "https".equalsIgnoreCase(uri.getScheme())) || uri.getPort() > 65535) {
                    throw new IllegalArgumentException("Enter an HTTP or HTTPS address with a host.");
                }
                break;
            case APP:
                ApplicationTarget app = (ApplicationTarget) value;
                app.arguments.forEach(SessionValidator::literal);
                if (app.workingDirectory != null) java.nio.file.Paths.get(name(app.workingDirectory));
                java.nio.file.Paths.get(target);
                break;
            case PATH: java.nio.file.Paths.get(target); break;
            case CMD: break;
            default: throw new IllegalArgumentException("Unknown target type.");
        }
    }
}
