package app.flowcue.app.desktop;

import javafx.scene.image.Image;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;

/** Converts AWT images to JavaFX images without the javafx-swing module. */
public final class Images {
    private Images() {
    }

    public static Image toFx(BufferedImage img) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageIO.write(img, "png", bos);
            return new Image(new ByteArrayInputStream(bos.toByteArray()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static Image icon(int size, IconPainter.Variant v) {
        return toFx(IconPainter.paint(size, v));
    }
}
