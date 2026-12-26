package linkmanager.ui.swing;

import java.awt.Font;
import javax.swing.*;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.metal.*;
import linkmanager.application.port.Appearance;

/** Install on the EDT before constructing windows or refreshing existing component trees. */
public final class AppearanceStyle {
    private AppearanceStyle() {}

    /** Apply theme colors and font defaults before Swing constructs or refreshes component trees. */
    public static void install(Appearance value) {
        try {
            // A fresh defaults table also removes the previous custom font sizes.
            MetalLookAndFeel.setCurrentTheme(value.theme == Appearance.Theme.DARK ? new Dark() : new OceanTheme());
            if (value.theme == Appearance.Theme.SYSTEM) {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } else {
                UIManager.setLookAndFeel(new MetalLookAndFeel());
            }
        } catch (ReflectiveOperationException | UnsupportedLookAndFeelException failure) {
            throw new IllegalStateException("Could not load the selected application theme.", failure);
        }
        UIDefaults defaults = UIManager.getLookAndFeelDefaults();
        if (value.theme == Appearance.Theme.DARK) {
            // Metal otherwise pairs the light tab text with the muted gray shadow.
            defaults.put("TabbedPane.unselectedBackground", MetalLookAndFeel.getWindowBackground());
        }
        if (value.points == 0) return;
        for (Object key : defaults.keySet().toArray()) {
            if (!key.toString().endsWith(".font")) continue;
            Font font = defaults.getFont(key);
            if (font != null) defaults.put(key, new FontUIResource(font.deriveFont((float) value.points)));
        }
    }

    /** Metal uses black for foreground text and white for editable backgrounds. */
    private static final class Dark extends DefaultMetalTheme {
        private final ColorUIResource text = new ColorUIResource(0xEFF2F6);
        private final ColorUIResource field = new ColorUIResource(0x202329);
        private final ColorUIResource panel = new ColorUIResource(0x30343C);
        private final ColorUIResource border = new ColorUIResource(0x707B8A);
        private final ColorUIResource muted = new ColorUIResource(0xAAB5C2);
        private final ColorUIResource accent = new ColorUIResource(0x94C5FF);
        private final ColorUIResource selection = new ColorUIResource(0x285783);
        private final ColorUIResource active = new ColorUIResource(0x375775);
        @Override public String getName() { return "Dark"; }
        @Override protected ColorUIResource getBlack() { return text; }
        @Override protected ColorUIResource getWhite() { return field; }
        @Override protected ColorUIResource getPrimary1() { return accent; }
        @Override protected ColorUIResource getPrimary2() { return selection; }
        @Override protected ColorUIResource getPrimary3() { return active; }
        @Override protected ColorUIResource getSecondary1() { return border; }
        @Override protected ColorUIResource getSecondary2() { return muted; }
        @Override protected ColorUIResource getSecondary3() { return panel; }
        @Override public ColorUIResource getMenuSelectedForeground() { return text; }
        @Override public ColorUIResource getHighlightedTextColor() { return text; }
    }
}
