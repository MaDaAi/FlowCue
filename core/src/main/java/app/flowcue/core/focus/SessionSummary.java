package app.flowcue.core.focus;

import java.time.Duration;

public record SessionSummary(SessionRecord record) {
    public Duration focus() {
        return Duration.ofMillis(record.focusMillis());
    }

    public Duration breaks() {
        return Duration.ofMillis(record.breakMillis());
    }
}
