package linkmanager.ui.swing;

import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import linkmanager.application.port.WindowLayout;

/** Keep the title bar reachable after monitor or desktop work area changes. */
final class WindowPlacement {
    private WindowPlacement() {}

    /** Choose usable window bounds from saved preferences and the available screens. */
    static Rectangle restore(WindowLayout layout, Rectangle defaults) {
        GraphicsEnvironment environment = GraphicsEnvironment.getLocalGraphicsEnvironment();
        Rectangle primary = workArea(environment.getDefaultScreenDevice());
        for (GraphicsDevice device : environment.getScreenDevices()) {
            Rectangle area = workArea(device);
            if (area.contains(layout.x, layout.y)) return fit(layout, defaults, area);
        }
        return fit(layout, defaults, primary);
    }

    /** Exclude desktop insets such as the taskbar from the usable rectangle. */
    private static Rectangle workArea(GraphicsDevice device) {
        java.awt.GraphicsConfiguration config = device.getDefaultConfiguration();
        Rectangle area = new Rectangle(config.getBounds());
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(config);
        area.x += insets.left;
        area.y += insets.top;
        area.width -= insets.left + insets.right;
        area.height -= insets.top + insets.bottom;
        return area;
    }

    /** Fit saved or default bounds inside the chosen work area. */
    static Rectangle fit(WindowLayout layout, Rectangle defaults, Rectangle area) {
        int width = Math.min(area.width, layout.width >= 320 ? layout.width : defaults.width);
        int height = Math.min(area.height, layout.height >= 240 ? layout.height : defaults.height);
        int right = area.x + area.width - width;
        int bottom = area.y + area.height - height;
        if (layout.width > 0 && layout.height > 0 && area.contains(layout.x, layout.y)) {
            return new Rectangle(Math.min(layout.x, right), Math.min(layout.y, bottom), width, height);
        }
        return new Rectangle(area.x + (area.width - width) / 2, area.y + (area.height - height) / 2, width, height);
    }
}
