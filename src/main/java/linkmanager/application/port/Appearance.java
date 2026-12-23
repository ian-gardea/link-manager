package linkmanager.application.port;

/** Portable display preferences. Zero leaves each component's native font size intact. */
public final class Appearance {
    public enum Theme {
        SYSTEM("System default"), LIGHT("Light"), DARK("Dark");

        private final String label;
        Theme(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public static final Appearance DEFAULT = new Appearance(Theme.SYSTEM, 0);
    public static final int MIN = 10, MAX = 24;
    public final Theme theme;
    public final int points;

    public Appearance(Theme theme, int points) {
        if (theme == null || points != 0 && (points < MIN || points > MAX)) throw new IllegalArgumentException();
        this.theme = theme;
        this.points = points;
    }
}
