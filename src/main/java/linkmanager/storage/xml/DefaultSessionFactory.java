package linkmanager.storage.xml;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Supplies initial XML for a newly reserved local default. */
public final class DefaultSessionFactory {
    private DefaultSessionFactory() {
    }

    /** Return fresh identifiers for this creation only. */
    public static byte[] contents() {
        // Generate both IDs per creation so independent portable defaults do not share an identity.
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<session version=\"2\" commitId=\"" + UUID.randomUUID() + "\">\n"
                + "  <tab id=\"" + UUID.randomUUID()
                + "\" name=\"Default\" automaticName=\"true\" sort=\"CUSTOM\"/>\n"
                + "</session>\n";
        return xml.getBytes(StandardCharsets.UTF_8);
    }
}
