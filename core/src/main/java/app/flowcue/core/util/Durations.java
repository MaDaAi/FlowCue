package app.flowcue.core.util;

import java.time.Duration;

public final class Durations {
    private Durations() {
    }

    /** 1:05:09 or 05:09. */
    public static String clock(Duration d) {
        if (d == null) {
            return "--:--";
        }
        long s = Math.max(0, d.getSeconds());
        long h = s / 3600;
        long m = (s % 3600) / 60;
        long sec = s % 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, sec) : String.format("%02d:%02d", m, sec);
    }

    /** 2h 05m, 45m, 30s. */
    public static String human(Duration d) {
        if (d == null) {
            return "-";
        }
        long s = Math.max(0, d.getSeconds());
        long h = s / 3600;
        long m = (s % 3600) / 60;
        if (h > 0) {
            return String.format("%dh %02dm", h, m);
        }
        if (m > 0) {
            return m + "m";
        }
        return s + "s";
    }

    public static String humanMillis(long millis) {
        return human(Duration.ofMillis(millis));
    }
}
