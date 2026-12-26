package linkmanager.storage.xml;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import linkmanager.application.port.SessionLimits;
import linkmanager.application.session.SessionEditingCheck;
import linkmanager.model.Section;
import linkmanager.model.Tab;
import linkmanager.model.target.LinkTarget.Kind;
import static linkmanager.model.SessionFixtures.link;

/** Round-trip each edit and classify legacy input without acquiring a native file handle. */
public final class XmlCheck {
    /** Check that validation identifies the reason instead of accepting a malformed document. */
    private static void reject(byte[] bytes, String reason) throws Exception {
        try {
            SessionReader.read(new ByteArrayInputStream(bytes));
            throw new AssertionError("Expected refusal: " + reason);
        } catch (java.io.IOException expected) {
            assert expected.getMessage().contains(reason) : expected;
        }
    }

    /** Exercise the accepted boundaries and reject the first byte, level or field beyond them. */
    private static void limits() throws Exception {
        reject("<!DOCTYPE session><session version='2'><tab/></session>".getBytes(StandardCharsets.UTF_8),
                "DOCTYPE");
        String prefix = "<session version='2'><tab><section><link targetType='";
        String suffix = "</target></link></section></tab></session>";
        String web = prefix + "WEB'><target>";
        reject((web + "file:///local" + suffix).getBytes(StandardCharsets.UTF_8), "HTTP");
        String host = " example.com ";
        assert SessionReader.read(new ByteArrayInputStream((web + host + suffix).getBytes(StandardCharsets.UTF_8)))
                .get(0).sections.get(0).links.get(0).target.value.equals(host);
        String app = prefix + "APP'><target><executable>a.exe</executable>";
        reject((app + "<arg><deep/></arg>" + suffix).getBytes(StandardCharsets.UTF_8), "six nested");
        StringBuilder fields = new StringBuilder(app);
        for (int i = 8; i < BoundedSessionXml.MAX_FIELDS; i++) fields.append("<arg/>");
        SessionReader.read(new ByteArrayInputStream((fields.toString() + suffix).getBytes(StandardCharsets.UTF_8)));
        reject((fields + "<arg/>" + suffix).getBytes(StandardCharsets.UTF_8), "elements and attributes");
        byte[] bytes = new byte[SessionLimits.MAX_BYTES + 1];
        Arrays.fill(bytes, (byte) ' ');
        byte[] valid = (web + host + suffix).getBytes(StandardCharsets.UTF_8);
        System.arraycopy(valid, 0, bytes, 0, valid.length);
        SessionReader.read(new ByteArrayInputStream(bytes, 0, SessionLimits.MAX_BYTES));
        reject(bytes, "32 MiB");
    }

    /** The original writer used a lowercase prefix and a separator. Older fixtures omit the separator. */
    private static void legacyCommands() throws Exception {
        String xml = "<Session><Tab ID='1' Name='Test'>"
                + "<Link ID='1' Name='a' Type='cmd' Target='command%3A+echo+one'/>"
                + "<Link ID='2' Name='b' Type='cmd' Target='CoMmAnD%3A%20%20echo+%2B+'/>"
                + "<Link ID='3' Name='c' Type='cmd' Target='COMMAND%3Aecho+three'/>"
                + "</Tab></Session>";
        LegacySessionV1 source = SessionReader.inspect(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), ignored -> {
                    throw new AssertionError("Expected 1.0 input");
                });
        byte[] converted = source.convert(new ArrayList<>());
        List<linkmanager.model.Link> links = SessionReader.read(new ByteArrayInputStream(converted))
                .get(0).sections.get(0).links;
        assert links.size() == 3;
        assert links.get(0).target.value.equals("echo one");
        assert links.get(1).target.value.equals(" echo + ");
        assert links.get(2).target.value.equals("echo three");
    }

    /** Preserve document order, empty sections and tabs even when all their links are skipped. */
    private static void legacySections() throws Exception {
        String xml = "<Session><Tab ID='8' Name='Startup'>"
                + "<Link ID='4' Name='雪' Type='http' Target='https://example.org/'/>"
                + "<Link ID='3' Name='One' Type='file' Target='CUSTOM_VAR'/>"
                + "<Link ID='2' Name='Empty' Type='sep' Target='SEPARATOR'/>"
                + "<Link ID='1' Name='____' Type='sep' Target='SEPARATOR'/>"
                + "<Link ID='0' Name='Share' Type='ftp' Target='\\\\host\\share'/>"
                + "</Tab><Tab ID='1' Name='Skipped'>"
                + "<Link ID='2' Name='Two' Type='file' Target='CUSTOM_VAR'/>"
                + "<Link ID='1' Name='Three' Type='file' Target='CUSTOM_VAR'/>"
                + "</Tab></Session>";
        LegacySessionV1 source = SessionReader.inspect(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), ignored -> {
                    throw new AssertionError("Expected legacy input");
                });
        List<String> skipped = new ArrayList<>();
        List<Tab> tabs = SessionReader.read(new ByteArrayInputStream(source.convert(skipped)));
        assert skipped.equals(Arrays.asList("Startup — One", "Skipped — Two", "Skipped — Three")) : skipped;
        assert tabs.size() == 2 && tabs.get(0).name.equals("Startup");
        assert tabs.get(1).name.equals("Skipped") && tabs.get(1).sections.isEmpty();
        List<Section> sections = tabs.get(0).sections;
        assert sections.size() == 3 && sections.get(0).name.equals("Default");
        assert sections.get(0).links.size() == 1 && sections.get(0).links.get(0).name.equals("雪");
        assert sections.get(0).links.get(0).target.kind == Kind.WEB;
        assert sections.get(1).name.equals("Empty") && sections.get(1).links.isEmpty();
        assert sections.get(2).name.equals("Section 2") && sections.get(2).links.size() == 1;
        assert sections.get(2).links.get(0).target.kind == Kind.PATH;
        assert sections.get(2).links.get(0).target.value.equals("\\\\host\\share");
    }

    /** Reproduce 1.0 writer classifications, including local Internet shortcuts marked http. */
    private static void legacyTargets() throws Exception {
        for (String[] sample : new String[][] {
                {"http", "www.example.org", "WEB"}, {"http", "https://example.org/a.url", "WEB"},
                {"http", "C:\\links\\site.URL", "PATH"}, {"file", "documents\\report.txt", "PATH"},
                {"ftp", "%windir%\\System32", "PATH"}, {"ftp", "\\\\host\\share", "PATH"},
                {"http", "www.bad host.org", ""}, {"file", "https://example.org", ""},
                {"ftp", "relative.txt", ""}, {"cmd", "command: echo %GG", ""}}) {
            String xml = "<Session><Tab ID='0' Name='Test'><Link ID='0' Name='Sample' Type='"
                    + sample[0] + "' Target='" + sample[1] + "'/></Tab></Session>";
            LegacySessionV1 legacy = SessionReader.inspect(new ByteArrayInputStream(
                    xml.getBytes(StandardCharsets.UTF_8)), current -> { throw new AssertionError(); });
            try {
                byte[] bytes = legacy.convert(new ArrayList<>());
                assert !sample[2].isEmpty() : sample[1];
                linkmanager.model.Link link = SessionReader.read(new ByteArrayInputStream(bytes))
                        .get(0).sections.get(0).links.get(0);
                assert link.target.kind.name().equals(sample[2]) && link.target.value.equals(sample[1]);
            } catch (java.io.IOException failure) {
                if (!sample[2].isEmpty()) throw failure;
            }
        }
    }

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
        List<String> skipped = new ArrayList<>();
        List<Tab> blank = SessionReader.read(new ByteArrayInputStream(legacy.convert(skipped)));
        assert skipped.isEmpty() && blank.size() == 1;
        assert blank.get(0).name.equals("Default") && blank.get(0).sections.isEmpty();
        legacySections();
        legacyTargets();
        legacyCommands();
        limits();
        System.out.println("XML passed");
    }
}
