package linkmanager.ui.swing;

import java.awt.Image;
import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.ImageIcon;

/** Shared application artwork. Keep the window usable if a resource is damaged. */
final class ApplicationIcons {
    static final List<Image> WINDOWS = load();

    private ApplicationIcons() {}

    private static List<Image> load() {
        List<Image> images = new ArrayList<>();
        for (int size : new int[] {16, 24, 32, 48, 64, 128, 256}) {
            URL url = ApplicationIcons.class.getResource("/icons/link-manager-" + size + ".png");
            if (url == null) continue;
            try {
                Image image = ImageIO.read(url);
                if (image != null) images.add(image);
            } catch (IOException ignored) {
                // Swing can select another size or use the platform default.
            }
        }
        return Collections.unmodifiableList(images);
    }

    static ImageIcon about() {
        for (Image image : WINDOWS) {
            if (image.getWidth(null) == 32) return new ImageIcon(image);
        }
        return null;
    }
}
