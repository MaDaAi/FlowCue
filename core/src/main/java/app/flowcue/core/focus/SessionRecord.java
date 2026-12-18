package app.flowcue.core.focus;

import java.time.Instant;

/** A finished (or recovered) session as stored in history. Durations are in milliseconds. */
public record SessionRecord(long id,
                            Instant startedAt,
                            Instant endedAt,
                            long focusMillis,
                            long breakMillis,
                            int breakCount,
                            SessionMode mode,
                            SessionStatus status,
                            Long profileId,
                            Long taskId,
                            Long projectId,
                            String intention) {
}
