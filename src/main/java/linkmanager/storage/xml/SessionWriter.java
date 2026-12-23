package linkmanager.storage.xml;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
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
import linkmanager.model.target.ApplicationTarget;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/** Encodes complete version 2 sessions in manual order. */
public final class SessionWriter {
    private SessionWriter() {
    }

    /** Stages XML in memory for validation before any disk mutation. */
    public static byte[] encode(List<Tab> tabs) throws IOException {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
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
            return output.toByteArray();
        } catch (TransformerException | ParserConfigurationException failure) {
            throw new IOException("Could not encode session XML", failure);
        }
    }

    /** Create the child in the parent's document and append it in model order. */
    private static Element child(Element parent, String tag) {
        Element element = parent.getOwnerDocument().createElement(tag);
        parent.appendChild(element);
        return element;
    }

    /** Attach stable identity and display name to a newly appended element. */
    private static Element named(Element parent, String tag, String id, String name) {
        Element element = child(parent, tag);
        element.setAttribute("id", id);
        element.setAttribute("name", name);
        return element;
    }

    /** Encode target-specific fields while preserving individual application argument boundaries. */
    private static void writeLink(Element group, Link link) {
        Element item = named(group, "link", link.id, link.name);
        item.setAttribute("targetType", link.target.kind.name());
        Element target = child(item, "target");
        if (!(link.target instanceof ApplicationTarget)) {
            target.setTextContent(link.target.value);
            return;
        }
        ApplicationTarget app = (ApplicationTarget) link.target;
        child(target, "executable").setTextContent(link.target.value);
        for (String argument : app.arguments) {
            child(target, "arg").setTextContent(argument);
        }
        if (app.workingDirectory != null) {
            child(target, "workingDirectory").setTextContent(app.workingDirectory);
        }
    }
}
