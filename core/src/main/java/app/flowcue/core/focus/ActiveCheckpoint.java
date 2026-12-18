package app.flowcue.core.focus;

import java.time.Instant;

/**
 * Periodic snapshot of the running session, persisted so a session can be recovered or safely
 * finalized after a crash, forced shutdown or restart. Time between the last checkpoint and the
 * restart is deliberately not counted, because FlowCue cannot know whether the user was working.
 */
public record ActiveCheckpoint(long sessionId,
                               FocusState state,
                               SessionConfig config,
                               Instant startedAt,
                               long focusMillis,
                               long breakMillis,
                               int breakCount,
                               long currentBreakMillis,
                               Long breakPlannedMillis,
                               int completedBlocks,
                               long blockStartFocusMillis,
                               Instant savedAt) {
}
