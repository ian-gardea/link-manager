package linkmanager.storage.xml;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import linkmanager.application.session.SessionEditingCheck;
import static linkmanager.model.SessionFixtures.link;

/** Round-trip each edit and classify legacy input without acquiring a native file handle. */
public final class XmlCheck {
    /** Run shared edits through XML encoding and decoding and check legacy classification separately. */
    public static void main(String[] args) throws Exception {
        SessionEditingCheck.run(tabs -> {
            byte[] xml = SessionWriter.encode(tabs);
            assert SessionReader.read(new ByteArrayInputStream(xml)).equals(tabs);
            assert SessionReader.inspect(new ByteArrayInputStream(xml), decoded -> {
                assert decoded.equals(tabs);
            }) == null;
        }, Arrays.asList(link("f1", "A.lnk"), link("f2", "z snow.txt")));
        byte[] xml = "<Session/>".getBytes(StandardCharsets.UTF_8);
        LegacySessionV1 legacy = SessionReader.inspect(new ByteArrayInputStream(xml), tabs -> {
            throw new AssertionError("Unexpected current session");
        });
        assert legacy != null;
        byte[] converted = legacy.convert(new ArrayList<>());
        assert SessionReader.read(new ByteArrayInputStream(converted)).size() == 1;
        System.out.println("XML passed");
    }
}
