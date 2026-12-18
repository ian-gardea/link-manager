package linkmanager.storage.session;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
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
    private SessionReader() {
    }

    /**
     * Reads tabs and their contents in file order.
     *
     * @param session selected session file
     * @return the tabs with their sections and link targets
     * @throws IOException if the file cannot be read or parsed as version 2 session XML
     */
    public static List<Tab> read(Path session) throws IOException {
        try (InputStream input = Files.newInputStream(session)) {
            return read(input);
        } catch (IOException failure) {
            throw new IOException("Could not load session " + session + "\n" + failure.getMessage(), failure);
        }
    }

    /** Applies the same secure parser settings to loaded and edited sessions. */
    static List<Tab> read(InputStream input) throws IOException {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setXIncludeAware(false);

            Element root = factory.newDocumentBuilder().parse(input).getDocumentElement();
            if (!"session".equals(root.getTagName()) || !"2".equals(root.getAttribute("version"))) {
                throw new IOException("Expected a version 2 session.");
            }

            return tabs(root);
        } catch (ParserConfigurationException | SAXException | IllegalArgumentException failure) {
            throw new IOException(failure.getMessage(), failure);
        }
    }

    private static List<Tab> tabs(Element root) throws IOException {
        List<Tab> tabs = new ArrayList<>();
        for (Element tab : children(root, "tab")) {
            List<Section> sections = new ArrayList<>();
            for (Element section : children(tab, "section")) {
                List<Link> links = new ArrayList<>();
                for (Element link : children(section, "link")) {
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

    /** Returns direct children with the requested name in document order. */
    private static List<Element> children(Element parent, String name) {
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
            return new Link(id, name, type, target.getTextContent(), Collections.emptyList(), null);
        }

        List<Element> executables = children(target, "executable");
        List<Element> directories = children(target, "workingDirectory");
        if (executables.size() != 1 || directories.size() > 1) {
            throw new IOException("Expected one executable and at most one working directory for link " + name);
        }
        List<String> arguments = new ArrayList<>();
        for (Element argument : children(target, "arg")) {
            arguments.add(argument.getTextContent());
        }
        String workingDirectory = directories.isEmpty() ? null : directories.get(0).getTextContent();
        return new Link(id, name, type, executables.get(0).getTextContent(), arguments, workingDirectory);
    }
}
