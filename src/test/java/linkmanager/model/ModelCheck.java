package linkmanager.model;

import java.util.*;
import linkmanager.model.target.*;
import static linkmanager.model.SessionFixtures.link;

/** Exercise typed values and stable projections without Swing or persistence. */
public final class ModelCheck {
    /** Verify typed targets and stable display ordering directly on model values. */
    public static void main(String[] args) {
        Link lower = link("lower","same");
        Link upper = link("upper","SAME");
        Section tied = new Section("tied","ties",Arrays.asList(lower,upper));
        for (String mode : Arrays.asList("NAME","TYPE","CUSTOM")) {
            Tab tab = new Tab("ties","ties",false,mode,Collections.singletonList(tied));
            assert LinkProjection.visibleLinks(tab,tied).equals(tied.links);
        }
        List<String> arguments = new ArrayList<>(Arrays.asList("", "two words"));
        ApplicationTarget app = new ApplicationTarget("a.exe", arguments, "folder");
        arguments.clear();
        assert app.arguments.size() == 2;
        assert !app.equals(new ApplicationTarget("a.exe", app.arguments, null));
        assert !new WebTarget("x").equals(new PathTarget("x"));
        try {
            LinkTarget.of("CMD", "echo", app.arguments, null);
            throw new AssertionError("Non-APP arguments accepted");
        } catch (IllegalArgumentException expected) {
            assert expected.getMessage().contains("arguments");
        }
        List<Link> links = Arrays.asList(new Link("4", "A", new CommandTarget("echo")),
                new Link("3", "B", app), new Link("2", "C", new WebTarget("https://example.org")),
                new Link("1", "D", new PathTarget("relative")));
        Section section = new Section("s", "Section", links);
        Tab tab = new Tab("t", "Tab", false, "TYPE", Collections.singletonList(section));
        List<Link> ordered = LinkProjection.visibleLinks(tab, section);
        for (int i = 0; i < 4; i++) assert ordered.get(i) == links.get(3 - i);
        assert section.links.equals(links);
        assert LinkProjection.visibleLinks(tab.withSort("TARGET"), section)
                .equals(Arrays.asList(links.get(1), links.get(0), links.get(2), links.get(3)));
        Link z = new Link("z", "Z", new ApplicationTarget("a.exe", Arrays.asList("z"), null));
        Link a = new Link("a", "A", new ApplicationTarget("a.exe", Arrays.asList("A"), null));
        Link tiedA = new Link("aa", "a", new ApplicationTarget("A.exe", Arrays.asList("a"), "work"));
        Section commands = new Section("apps", "Apps", Arrays.asList(z, a, tiedA));
        assert a.target.displayText().equals("\"a.exe\" \"A\"");
        assert LinkProjection.visibleLinks(tab.withSort("TARGET"), commands).equals(Arrays.asList(a, tiedA, z));
        assert LinkProjection.visibleLinks(tab.withSort("CUSTOM"), commands).get(0) == z;
        List<Tab> source = new ArrayList<>(Collections.singletonList(tab));
        SessionSnapshot snapshot = new SessionSnapshot(source);
        source.clear();
        assert snapshot.tabs.get(0) == tab;
        System.out.println("Model passed");
    }
}
