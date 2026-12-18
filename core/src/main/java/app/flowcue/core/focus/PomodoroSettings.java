package app.flowcue.core.focus;

import java.time.Duration;

public record PomodoroSettings(Duration focus, Duration shortBreak, Duration longBreak,
                               int blocksBeforeLongBreak, boolean autoStartBreaks) {
    public static final PomodoroSettings DEFAULT = new PomodoroSettings(
            Duration.ofMinutes(25), Duration.ofMinutes(5), Duration.ofMinutes(15), 4, true);

    public PomodoroSettings {
        requirePositive(focus, "focus");
        requirePositive(shortBreak, "shortBreak");
        requirePositive(longBreak, "longBreak");
        if (blocksBeforeLongBreak < 1) {
            throw new IllegalArgumentException("blocksBeforeLongBreak must be >= 1");
        }
    }

    private static void requirePositive(Duration d, String name) {
        if (d == null || d.isNegative() || d.isZero()) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }
}
