package app.flowcue.app.service;

import app.flowcue.app.AppContext;
import javafx.application.Platform;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;

import java.util.function.BiConsumer;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;

/**
 * Desktop notifications (through the tray icon where available) and in-app banners.
 * Notifications are informational only; none require action to keep focusing.
 */
public final class Notifier {
    public enum Level { INFO, SUCCESS, WARN, ERROR }

    public record Banner(String text, Level level, String actionLabel, Runnable action) {
    }

    private final AppContext ctx;
    private final ObjectProperty<Banner> banner = new SimpleObjectProperty<>();
    private volatile BiConsumer<String, String> desktopSink;

    public Notifier(AppContext ctx) {
        this.ctx = ctx;
    }

    public ObjectProperty<Banner> bannerProperty() {
        return banner;
    }

    /** Installed by the tray once it exists. */
    public void setDesktopSink(BiConsumer<String, String> sink) {
        this.desktopSink = sink;
    }

    public void banner(String text, Level level) {
        banner(text, level, null, null);
    }

    public void banner(String text, Level level, String actionLabel, Runnable action) {
        Platform.runLater(() -> banner.set(new Banner(text, level, actionLabel, action)));
    }

    public void clearBanner() {
        Platform.runLater(() -> banner.set(null));
    }

    /** Shows a system notification if enabled; falls back to an in-app banner. */
    public void notify(String title, String text) {
        if (!ctx.settings().focusNotifications) {
            return;
        }
        BiConsumer<String, String> sink = desktopSink;
        if (sink != null) {
            sink.accept(title, text);
        } else {
            banner(title + " - " + text, Level.INFO);
        }
    }

    /** A soft two-note chime generated in memory (no bundled audio files needed). */
    public void chime() {
        if (!ctx.settings().activationSound) {
            return;
        }
        Thread t = new Thread(() -> {
            float rate = 44_100f;
            AudioFormat fmt = new AudioFormat(rate, 16, 1, true, false);
            try (SourceDataLine line = AudioSystem.getSourceDataLine(fmt)) {
                line.open(fmt);
                line.start();
                for (double freq : new double[]{660, 880}) {
                    int n = (int) (rate * 0.14);
                    byte[] buf = new byte[n * 2];
                    for (int i = 0; i < n; i++) {
                        double env = Math.sin(Math.PI * i / n);
                        short v = (short) (Math.sin(2 * Math.PI * freq * i / rate) * env * 6000);
                        buf[2 * i] = (byte) v;
                        buf[2 * i + 1] = (byte) (v >> 8);
                    }
                    line.write(buf, 0, buf.length);
                }
                line.drain();
            } catch (Exception ignored) {
                // no audio device: silently skip
            }
        }, "flowcue-chime");
        t.setDaemon(true);
        t.start();
    }
}
