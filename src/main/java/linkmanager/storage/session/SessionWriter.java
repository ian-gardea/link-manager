package linkmanager.storage.session;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import linkmanager.model.Link;
import linkmanager.model.Section;
import linkmanager.model.Tab;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/** Encodes complete version 2 sessions in manual order. */
final class SessionWriter {
    private SessionWriter() {
    }

    /** Writes only to a staging file. The store validates and publishes the result. */
    static void write(Path file, List<Tab> tabs) throws IOException {
        try (OutputStream output = Files.newOutputStream(file)) {
            Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
            Element root = doc.createElement("session");
            doc.appendChild(root);
            root.setAttribute("version", "2");
            root.setAttribute("commitId", UUID.randomUUID().toString());
            for (Tab tab : tabs) {
                Element page = named(root, "tab", tab.id, tab.name);
                page.setAttribute("automaticName", Boolean.toString(tab.automaticName));
                page.setAttribute("sort", tab.sort);
                for (Section section : tab.sections) {
                    Element group = named(page, "section", section.id, section.name);
                    group.setAttribute("type", "section");
                    for (Link link : section.links) {
                        writeLink(group, link);
                    }
                }
            }
            javax.xml.transform.Transformer serializer = TransformerFactory.newInstance().newTransformer();
            serializer.setOutputProperty(OutputKeys.INDENT, "yes");
            serializer.transform(new DOMSource(doc), new StreamResult(output));
        } catch (TransformerException | ParserConfigurationException failure) {
            throw new IOException("Could not encode session XML", failure);
        }
    }

    private static Element child(Element parent, String tag) {
        Element element = parent.getOwnerDocument().createElement(tag);
        parent.appendChild(element);
        return element;
    }

    private static Element named(Element parent, String tag, String id, String name) {
        Element element = child(parent, tag);
        element.setAttribute("id", id);
        element.setAttribute("name", name);
        return element;
    }

    private static void writeLink(Element group, Link link) {
        Element item = named(group, "link", link.id, link.name);
        item.setAttribute("targetType", link.targetType);
        Element target = child(item, "target");
        if (!"APP".equals(link.targetType)) {
            target.setTextContent(link.target);
            return;
        }
        child(target, "executable").setTextContent(link.target);
        for (String argument : link.arguments) {
            child(target, "arg").setTextContent(argument);
        }
        if (link.workingDirectory != null) {
            child(target, "workingDirectory").setTextContent(link.workingDirectory);
        }
    }
}
