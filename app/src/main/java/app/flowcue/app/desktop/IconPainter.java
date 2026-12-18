package app.flowcue.app.desktop;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Draws the original FlowCue mark: an open focus ring around a five-bar audio waveform.
 * Used for the window/tray icons at runtime and to generate the packaged icon files.
 */
public final class IconPainter {
    public enum Variant { OFF, FOCUS, BREAK }

    private static final Color BG = new Color(0x10, 0x12, 0x16);
    private static final Color ACCENT = new Color(0xA7, 0xE8, 0xBC);
    private static final Color AMBER = new Color(0xF2, 0xC8, 0x79);
    private static final Color GREY = new Color(0x9D, 0xA7, 0xAE);
    private static final double[] BARS = {0.34, 0.62, 1.0, 0.72, 0.42};

    private IconPainter() {
    }

    public static BufferedImage paint(int size, Variant v) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        double s = size;
        Color ring = switch (v) {
            case OFF -> ACCENT;
            case FOCUS -> ACCENT;
            case BREAK -> AMBER;
        };
        // background tile (rounded square), keeps the mark legible on any taskbar colour
        g.setColor(BG);
        g.fill(new RoundRectangle2D.Double(0, 0, s, s, s * 0.44, s * 0.44));
        // focus ring: open arc with a gap at the top right, like a dial about to close
        double stroke = Math.max(1.6, s * 0.085);
        double inset = s * 0.16;
        g.setStroke(new BasicStroke((float) stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(ring);
        g.draw(new Arc2D.Double(inset, inset, s - 2 * inset, s - 2 * inset, 70, 300, Arc2D.OPEN));
        // dot closing the ring
        double r = stroke * 0.62;
        double cx = s / 2 + (s / 2 - inset) * Math.cos(Math.toRadians(40));
        double cy = s / 2 - (s / 2 - inset) * Math.sin(Math.toRadians(40));
        g.fill(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
        // waveform bars
        Color bars = v == Variant.OFF ? GREY.brighter() : new Color(0xF5, 0xF7, 0xFA);
        g.setColor(bars);
        double area = s * 0.36;
        double barW = Math.max(1.0, area / 9);
        double gap = (area - BARS.length * barW) / (BARS.length - 1);
        double x0 = (s - area) / 2;
        for (int i = 0; i < BARS.length; i++) {
            double h = Math.max(barW, area * BARS[i]);
            double x = x0 + i * (barW + gap);
            g.fill(new RoundRectangle2D.Double(x, (s - h) / 2, barW, h, barW, barW));
        }
        g.dispose();
        return img;
    }

    /** Writes a multi-resolution .ico with PNG-compressed entries (supported since Windows Vista). */
    public static void writeIco(Path file, int... sizes) throws IOException {
        List<byte[]> pngs = new ArrayList<>();
        for (int sz : sizes) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageIO.write(paint(sz, Variant.OFF), "png", bos);
            pngs.add(bos.toByteArray());
        }
        ByteBuffer header = ByteBuffer.allocate(6 + 16 * sizes.length).order(ByteOrder.LITTLE_ENDIAN);
        header.putShort((short) 0).putShort((short) 1).putShort((short) sizes.length);
        int offset = 6 + 16 * sizes.length;
        for (int i = 0; i < sizes.length; i++) {
            int sz = sizes[i];
            header.put((byte) (sz >= 256 ? 0 : sz)).put((byte) (sz >= 256 ? 0 : sz)).put((byte) 0).put((byte) 0);
            header.putShort((short) 1).putShort((short) 32).putInt(pngs.get(i).length).putInt(offset);
            offset += pngs.get(i).length;
        }
        try (OutputStream os = Files.newOutputStream(file)) {
            os.write(header.array());
            for (byte[] p : pngs) {
                os.write(p);
            }
        }
    }

    /** Generates the packaging icons: {@code IconPainter <outputDir>}. */
    public static void main(String[] args) throws IOException {
        Path out = Path.of(args.length > 0 ? args[0] : "assets/icons");
        Files.createDirectories(out);
        for (int sz : new int[]{16, 24, 32, 48, 64, 128, 256, 512, 1024}) {
            ImageIO.write(paint(sz, Variant.OFF), "png", out.resolve("flowcue-" + sz + ".png").toFile());
        }
        writeIco(out.resolve("flowcue.ico"), 16, 24, 32, 48, 64, 128, 256);
        for (Variant v : Variant.values()) {
            ImageIO.write(paint(64, v), "png", out.resolve("tray-" + v.name().toLowerCase() + ".png").toFile());
        }
    }
}
