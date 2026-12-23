package linkmanager.application.port;

/** Portable display preferences. Zero leaves each component's native font size intact. */
public final class Appearance {
    /** Theme choices shared by the INI reader and the settings dialog. */
    public enum Theme {
        SYSTEM("System default"), LIGHT("Light"), DARK("Dark");

        private final String label;
        Theme(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public static final Appearance DEFAULT = new Appearance(Theme.SYSTEM, 0);
    /** Inclusive point-size bounds for an explicit font override. */
    public static final int MIN = 10, MAX = 24;
    public final Theme theme;
    /** Zero requests the theme's default font size. */
    public final int points;

    /** Pair a theme with its font override for a single application of the style. */
    public Appearance(Theme theme, int points) {
        if (theme == null || points != 0 && (points < MIN || points > MAX)) throw new IllegalArgumentException();
        this.theme = theme;
        this.points = points;
    }
}
