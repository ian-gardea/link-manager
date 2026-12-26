package linkmanager.storage.xml;

import java.io.IOException;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import linkmanager.application.port.SessionStorage;
import linkmanager.application.session.SessionValidator;
import linkmanager.model.Link;
import linkmanager.model.Section;
import linkmanager.model.Tab;
import org.w3c.dom.Element;

/** Validated unversioned 1.0 input. Convert in document order only after explicit consent. */
public final class LegacySessionV1 implements SessionStorage.Legacy {
    private final List<Element> tabs;

    /** Validate the legacy hierarchy before offering conversion to the user. */
    LegacySessionV1(Element root) throws IOException {
        if (root.hasAttributes()) {
            throw new IOException("Unrecognized legacy session attributes.");
        }
        SessionReader.requireChildren(root, "Tab");
        tabs = SessionReader.children(root, "Tab");
        for (Element tab : tabs) {
            require(tab, "ID", "Name");
            SessionReader.requireChildren(tab, "Link");
            for (Element link : SessionReader.children(tab, "Link")) {
                require(link, "ID", "Name", "Type", "Target");
                SessionReader.requireChildren(link);
                if (!link.getTextContent().trim().isEmpty()) {
                    throw new IOException("Unexpected text in legacy link.");
                }
            }
        }
    }

    /** Require the legacy attributes used by conversion before accessing their values. */
    private static void require(Element element, String... attributes) throws IOException {
        for (String attribute : attributes) {
            if (!element.hasAttribute(attribute)) {
                throw new IOException("Missing " + attribute + " on legacy " + element.getTagName());
            }
        }
    }

    /** Allocate a new persistent identifier for a converted element. */
    private static String id() {
        return UUID.randomUUID().toString();
    }

    /** Return complete version 2 XML and append skipped entries to the caller's summary. */
    public byte[] convert(List<String> skipped) throws IOException {
        List<Tab> result = new ArrayList<>();
        for (Element tab : tabs) {
            String name = tab.getAttribute("Name");
            if (name.trim().isEmpty()) {
                name = "Default";
            }
            List<Section> sections = new ArrayList<>();
            List<Link> links = new ArrayList<>();
            String section = null;
            int separators = 0;
            for (Element item : SessionReader.children(tab, "Link")) {
                String label = item.getAttribute("Name");
                String target = item.getAttribute("Target");
                String type = item.getAttribute("Type");
                if (target.contains("CUSTOM_VAR")) {
                    skipped.add(name + " — " + label);
                } else if ("sep".equals(type)) {
                    if (section != null) {
                        sections.add(new Section(id(), section, links));
                    }
                    links = new ArrayList<>();
                    separators++;
                    section = label.trim().matches("_*") ? "Section " + separators : label;
                } else {
                    if (section == null) {
                        section = "Default";
                    }
                    links.add(convertLink(label, type, target));
                }
            }
            if (section != null) {
                sections.add(new Section(id(), section, links));
            }
            result.add(new Tab(id(), name, false, "CUSTOM", sections));
        }
        if (result.isEmpty()) {
            return DefaultSessionFactory.contents();
        }
        return SessionWriter.encode(result);
    }

    /** Map legacy target text to a typed entry while preserving supported launch details. */
    private static Link convertLink(String name, String type, String target) throws IOException {
        String kind;
        // The 1.0 writer classified www hosts and Windows .url files alike as http.
        // Check web prefixes first so an HTTPS address ending in .url stays a URL.
        boolean web = target.matches("(?i)(https?://|www\\.).+");
        boolean shortcut = target.toLowerCase(java.util.Locale.ROOT).endsWith(".url");
        boolean network = target.startsWith("\\\\") || target.regionMatches(true, 0, "%WINDIR%", 0, 8);
        if ("http".equals(type) && web) {
            kind = "WEB";
        } else if (("file".equals(type) && !network && !web && !target.equalsIgnoreCase("SEPARATOR"))
                || ("http".equals(type) && shortcut && !network)
                || ("ftp".equals(type) && network)) {
            kind = "PATH";
        } else if ("cmd".equals(type)) {
            try {
                target = URLDecoder.decode(target, "UTF-8");
            } catch (IllegalArgumentException malformed) {
                throw new IOException("Invalid encoded command for " + name, malformed);
            }
            String marker = "COMMAND:";
            if (!target.regionMatches(true, 0, marker, 0, marker.length()) || target.indexOf('\uFFFD') >= 0) {
                throw new IOException("Invalid legacy command for " + name);
            }
            // 1.0 separates the marker with one space. Keep any further whitespace in the command.
            int start = marker.length();
            if (target.startsWith(" ", start)) start++;
            target = target.substring(start);
            if (target.trim().isEmpty()) throw new IOException("Empty legacy command for " + name);
            kind = "CMD";
        } else {
            throw new IOException("Unsupported or conflicting legacy target for " + name + " (" + type + ")");
        }
        Link link = new Link(id(), name, kind, target, Collections.emptyList(), null);
        try {
            SessionValidator.validateTarget(link.target);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid legacy target for " + name + " (" + type + ")", invalid);
        }
        return link;
    }
}
