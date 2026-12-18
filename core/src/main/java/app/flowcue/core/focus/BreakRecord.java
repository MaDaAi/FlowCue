package app.flowcue.core.focus;

import java.time.Instant;

/** @param plannedMillis null when the break was unlimited */
public record BreakRecord(long sessionId, Instant startedAt, Instant endedAt, long actualMillis, Long plannedMillis) {
}
