package app.flowcue.app;

import app.flowcue.app.desktop.IconPainter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class AppHelpersTest {

    @Test
    void iconIsDrawnAtSmallAndLargeSizes() {
        for (int size : new int[]{16, 32, 256}) {
            BufferedImage img = IconPainter.paint(size, IconPainter.Variant.FOCUS);
            assertEquals(size, img.getWidth());
            int centre = img.getRGB(size / 2, size / 2);
            assertNotEquals(0, centre >>> 24, "centre is opaque (waveform/background)");
        }
    }

    @Test
    void icoFileHasValidHeader(@TempDir Path dir) throws Exception {
        Path ico = dir.resolve("x.ico");
        IconPainter.writeIco(ico, 16, 32, 256);
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(ico)).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0, b.getShort());
        assertEquals(1, b.getShort());
        assertEquals(3, b.getShort());
    }

    @Test
    void dataDirOverride(@TempDir Path dir) {
        System.setProperty("flowcue.home", dir.toString());
        try {
            assertEquals(dir, AppPaths.dataDir());
            assertEquals(dir.resolve("flowcue.db"), AppPaths.database());
        } finally {
            System.clearProperty("flowcue.home");
        }
    }
}
