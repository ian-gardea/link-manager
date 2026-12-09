package linkmanager.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** An immutable saved link with its identity and target fields. */
public final class Link {
    /** The link's saved identifier. */
    public final String id;
    /** The link's display name. */
    public final String name;
    /** The saved target type, such as WEB or APP. */
    public final String targetType;
    /** The literal target for PATH, WEB and CMD, or the executable for APP. */
    public final String target;
    /** APP arguments in call order, including empty arguments. */
    public final List<String> arguments;
    /** The optional APP working directory, or null if absent. */
    public final String workingDirectory;

    /** Creates a link and snapshots its argument list. */
    public Link(String id, String name, String targetType, String target,
            List<String> arguments, String workingDirectory) {
        this.id = id;
        this.name = name;
        this.targetType = targetType;
        this.target = target;
        this.arguments = Collections.unmodifiableList(new ArrayList<>(arguments));
        this.workingDirectory = workingDirectory;
    }
}
