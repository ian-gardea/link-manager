import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import javax.imageio.ImageIO;

/** Run from the repository root with a JDK. The ICO embeds the exact Swing PNGs. */
public final class BuildIcons {
    private static final int[] SIZES = {16, 24, 32, 48, 64, 128, 256};

    private static BufferedImage draw(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.scale(size / 128.0, size / 128.0);
        g.setPaint(new GradientPaint(14, 4, new Color(0x1969bf), 104, 123, new Color(0x102659)));
        g.fill(new RoundRectangle2D.Double(2, 2, 124, 124, 32, 32));
        g.translate(64, 64);
        g.rotate(-Math.PI / 4);
        g.setStroke(new BasicStroke(size <= 24 ? 13 : 12, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D link = new Path2D.Double();
        link.moveTo(8, -18);
        link.lineTo(32, -18);
        link.curveTo(56, -18, 56, 18, 32, 18);
        link.lineTo(8, 18);
        g.setColor(Color.WHITE);
        g.draw(link);
        g.rotate(Math.PI);
        g.setColor(new Color(0x63f4dc));
        g.draw(link);
        g.setColor(Color.WHITE);
        g.draw(new Line2D.Double(-19, 0, 19, 0));
        g.dispose();
        return image;
    }

    public static void main(String[] args) throws IOException {
        Path folder = Files.createDirectories(Paths.get("src/main/resources/icons"));
        ByteBuffer directory = ByteBuffer.allocate(6 + 16 * SIZES.length).order(ByteOrder.LITTLE_ENDIAN);
        directory.putShort((short) 0).putShort((short) 1).putShort((short) SIZES.length);
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        for (int size : SIZES) {
            Path file = folder.resolve("link-manager-" + size + ".png");
            ImageIO.write(draw(size), "png", file.toFile());
            byte[] png = Files.readAllBytes(file);
            // ICO uses zero for 256 pixels. Offsets start at the beginning of the file.
            directory.put((byte) size).put((byte) size).putShort((short) 0);
            directory.putShort((short) 1).putShort((short) 32);
            directory.putInt(png.length).putInt(directory.capacity() + data.size());
            data.write(png);
        }
        try (OutputStream out = Files.newOutputStream(Paths.get("packaging/windows/LinkManager.ico"))) {
            out.write(directory.array());
            data.writeTo(out);
        }
    }
}
