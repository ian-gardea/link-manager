package linkmanager.application.port;

import java.io.IOException;

/** Window-wide preferences. The final visible column fills the remaining space. */
public final class WindowLayout {
    public static final WindowLayout DEFAULT = new WindowLayout(true, true, 240, 90, 0, 0, 0, 0, -1, false);
    public final boolean showType, showTarget;
    public final int nameWidth, typeWidth;

    public final int x, y, width, height, divider;
    public final boolean maximized;

    public WindowLayout(boolean showType, boolean showTarget, int nameWidth, int typeWidth,
            int x, int y, int width, int height, int divider, boolean maximized) {
        this.showType = showType;
        this.showTarget = showTarget;
        this.nameWidth = nameWidth;
        this.typeWidth = typeWidth;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.divider = divider;
        this.maximized = maximized;
    }

    public WindowLayout withColumns(boolean type, boolean target, int namePixels, int typePixels) {
        return new WindowLayout(type, target, namePixels, typePixels, x, y, width, height, divider, maximized);
    }

    public WindowLayout withWindow(int left, int top, int w, int h, int split, boolean full) {
        return new WindowLayout(showType, showTarget, nameWidth, typeWidth, left, top, w, h, split, full);
    }

    public interface Writer {
        void save(WindowLayout previous, WindowLayout next) throws IOException;
    }
}
