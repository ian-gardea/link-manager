package linkmanager.ui.swing;

import java.net.URI;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;
import linkmanager.model.target.LinkTarget;
import linkmanager.model.target.WebTarget;

/** Display names for new links, using the parsed target without its arguments. */
final class LinkNames {
    private LinkNames() {}

    /** Suggest a display label from the target without opening the resource. */
    static String suggest(LinkTarget.Kind kind, String value) {
        if (kind == LinkTarget.Kind.WEB) return Objects.toString(URI.create(WebTarget.address(value)).getHost(), "");
        Path file = Paths.get(value).getFileName();
        return file == null ? value : file.toString();
    }
}
