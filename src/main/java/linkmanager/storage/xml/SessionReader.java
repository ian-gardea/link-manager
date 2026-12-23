package linkmanager.storage.xml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import linkmanager.model.Link;
import linkmanager.model.Section;
import linkmanager.model.Tab;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;

/** Reads the tabs, sections, and links of a version 2 session without modifying the file. */
public final class SessionReader {

    /** Classify a reserved file once, returning legacy input only when conversion needs consent. */
    public static LegacySessionV1 inspect(InputStream input, java.util.function.Consumer<List<Tab>> current)
            throws IOException {
        Element document = root(input);
        if ("Session".equals(document.getTagName()) && !document.hasAttribute("version")) {
            return new LegacySessionV1(document);
        }
        current.accept(decode(document));
        return null;
    }

    private SessionReader() {
    }

    /** Decode a supplied snapshot. The caller owns and closes the stream. */
    public static List<Tab> read(InputStream input) throws IOException {
        return decode(root(input));
    }

    /** Both recognized versions use the same hardened document parser. */
    private static Element root(InputStream input) throws IOException {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setXIncludeAware(false);

            return factory.newDocumentBuilder().parse(input).getDocumentElement();
        } catch (ParserConfigurationException | SAXException | IllegalArgumentException failure) {
            throw new IOException(failure.getMessage(), failure);
        }
    }

    /** Reject unrecognized structures instead of silently dropping entries on the next save. */
    private static List<Tab> decode(Element root) throws IOException {
        if (!"session".equals(root.getTagName()) || !"2".equals(root.getAttribute("version"))) {
            throw new IOException("Expected a version 2 session.");
        }
        java.util.Set<String> ids = new java.util.HashSet<>();
        requireChildren(root, "tab");
        List<Tab> tabs = new ArrayList<>();
        for (Element tab : children(root, "tab")) {
            unique(tab, ids);
            requireChildren(tab, "section");
            if (!tab.getAttribute("sort").matches("CUSTOM|NAME|TYPE|TARGET|")
                    || !tab.getAttribute("automaticName").matches("true|false|")) {
                throw new IOException("Unknown tab sort or automatic name setting.");
            }
            List<Section> sections = new ArrayList<>();
            for (Element section : children(tab, "section")) {
                unique(section, ids);
                requireChildren(section, "link");
                if (!section.getAttribute("type").matches("section|")) {
                    throw new IOException("Invalid section type.");
                }
                List<Link> links = new ArrayList<>();
                for (Element link : children(section, "link")) {
                    unique(link, ids);
                    requireChildren(link, "target");
                    links.add(readLink(link));
                }
                sections.add(new Section(section.getAttribute("id"), section.getAttribute("name"), links));
            }
            tabs.add(new Tab(tab.getAttribute("id"), tab.getAttribute("name"),
                    Boolean.parseBoolean(tab.getAttribute("automaticName")), tab.getAttribute("sort"), sections));
        }
        if (tabs.isEmpty()) {
            throw new IOException("Expected at least one tab.");
        }
        return Collections.unmodifiableList(tabs);
    }

    /** Reject duplicate identifiers before ambiguous entries can reach the editor. */
    private static void unique(Element element, java.util.Set<String> ids) throws IOException {
        String id = element.getAttribute("id");
        if (!id.isEmpty() && !ids.add(id)) {
            throw new IOException("Duplicate session identifier " + id);
        }
    }

    /** Check direct child elements against the allowed vocabulary for this parent. */
    static void requireChildren(Element parent, String... allowed) throws IOException {
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element && !java.util.Arrays.asList(allowed).contains(node.getNodeName())) {
                throw new IOException("Unexpected " + node.getNodeName() + " in " + parent.getTagName());
            }
            if (allowed.length > 0 && node instanceof org.w3c.dom.Text && !node.getNodeValue().trim().isEmpty()) {
                throw new IOException("Unexpected text in " + parent.getTagName());
            }
        }
    }

    /** Returns direct children with the requested name in document order. */
    static List<Element> children(Element parent, String name) {
        List<Element> matching = new ArrayList<>();
        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element && name.equals(child.getNodeName())) {
                matching.add((Element) child);
            }
        }
        return matching;
    }

    /** Reads a link while preserving APP arguments and its optional working directory. */
    private static Link readLink(Element link) throws IOException {
        String name = link.getAttribute("name");
        List<Element> targets = children(link, "target");
        if (targets.size() != 1) {
            throw new IOException("Expected one target for link " + name);
        }
        Element target = targets.get(0);
        String id = link.getAttribute("id");
        String type = link.getAttribute("targetType");
        if (!"APP".equals(type)) {
            requireChildren(target);
            if (!type.matches("WEB|PATH|CMD") || target.getTextContent().trim().isEmpty()) {
                throw new IOException("Invalid target for link " + name);
            }
            return new Link(id, name, type, target.getTextContent(), Collections.emptyList(), null);
        }

        requireChildren(target, "executable", "arg", "workingDirectory");
        List<Element> executables = children(target, "executable");
        List<Element> directories = children(target, "workingDirectory");
        if (executables.size() != 1 || directories.size() > 1
                || executables.get(0).getTextContent().trim().isEmpty()) {
            throw new IOException("Expected one executable and at most one working directory for link " + name);
        }
        boolean first = true;
        boolean directorySeen = false;
        for (Node child = target.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element) {
                if (directorySeen || (first && !"executable".equals(child.getNodeName()))) {
                    throw new IOException("Unexpected APP target order for " + name);
                }
                first = false;
                directorySeen = "workingDirectory".equals(child.getNodeName());
                requireChildren((Element) child);
            }
        }
        List<String> arguments = new ArrayList<>();
        for (Element argument : children(target, "arg")) {
            arguments.add(argument.getTextContent());
        }
        String workingDirectory = directories.isEmpty() ? null : directories.get(0).getTextContent();
        return new Link(id, name, type, executables.get(0).getTextContent(), arguments, workingDirectory);
    }
}
