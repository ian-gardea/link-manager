package linkmanager.storage.xml;

import java.io.IOException;
import java.io.InputStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import linkmanager.application.port.SessionLimits;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/** Check structural limits before adding nodes to the tree used by both session formats. */
final class BoundedSessionXml extends DefaultHandler {
    static final int MAX_FIELDS = 150000;
    private final Document document;
    private Node parent;
    private int depth, fields;
    private final StringBuilder text = new StringBuilder();

    private BoundedSessionXml() throws ParserConfigurationException {
        document = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        parent = document;
    }

    /** Leave the caller's stream open and reject excessive input before constructing the next node. */
    static Element root(InputStream source) throws IOException {
        try {
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setXIncludeAware(false);
            SAXParser parser = factory.newSAXParser();
            parser.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            parser.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            BoundedSessionXml tree = new BoundedSessionXml();
            parser.parse(new InputStream() {
                private int count;

                @Override public int read() throws IOException {
                    int value = source.read();
                    if (value >= 0) SessionLimits.checkBytes(++count);
                    return value;
                }

                @Override public int read(byte[] bytes, int offset, int length) throws IOException {
                    int read = source.read(bytes, offset, Math.min(length, SessionLimits.MAX_BYTES - count + 1));
                    if (read > 0) SessionLimits.checkBytes(count += read);
                    return read;
                }
            }, tree);
            return tree.document.getDocumentElement();
        } catch (ParserConfigurationException | SAXException | IllegalArgumentException failure) {
            throw new IOException(failure.getMessage(), failure);
        }
    }

    @Override public void startElement(String uri, String local, String name, Attributes attributes)
            throws SAXException {
        // The deepest legal element is an APP field under session/tab/section/link/target.
        if (++depth > 6) throw new SAXException("Session XML exceeds six nested levels.");
        fields += 1 + attributes.getLength();
        if (fields > MAX_FIELDS) throw new SAXException("Session exceeds 150000 XML elements and attributes.");
        flushText();
        Element child = document.createElement(name);
        for (int i = 0; i < attributes.getLength(); i++) {
            child.setAttribute(attributes.getQName(i), attributes.getValue(i));
        }
        parent.appendChild(child);
        parent = child;
    }

    /** Coalesce split character callbacks, including references and CDATA, into one node per gap. */
    @Override public void characters(char[] chars, int offset, int length) {
        if (parent != document) text.append(chars, offset, length);
    }

    /** Preserve character data on the correct side of each element boundary. */
    private void flushText() {
        if (text.length() > 0) {
            parent.appendChild(document.createTextNode(text.toString()));
            text.setLength(0);
        }
    }

    @Override public void endElement(String uri, String local, String name) {
        flushText();
        parent = parent.getParentNode();
        depth--;
    }
}
