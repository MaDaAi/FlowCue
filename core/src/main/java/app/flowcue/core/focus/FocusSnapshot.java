package app.flowcue.core.focus;

import java.time.Duration;
import java.time.Instant;

/**
 * Read-only view of the engine at one moment. All durations are already adjusted for excluded
 * sleep time.
 *
 * @param focusTarget    current focus target (countdown target, pomodoro block) or null
 * @param breakPlanned   planned length of the current break, null if unlimited or not on a break
 */
public record FocusSnapshot(FocusState state,
                            long sessionId,
                            Instant sessionStart,
                            Duration focusElapsed,
                            Duration breakElapsed,
                            Duration currentBreakElapsed,
                            Duration breakPlanned,
                            Duration focusTarget,
                            Duration blockElapsed,
                            int completedBlocks,
                            int breakCount,
                            SessionConfig config) {

    public static FocusSnapshot off() {
        return new FocusSnapshot(FocusState.OFF, -1, null, Duration.ZERO, Duration.ZERO, Duration.ZERO,
                null, null, Duration.ZERO, 0, 0, null);
    }

    public Duration focusRemaining() {
        if (focusTarget == null) {
            return null;
        }
        Duration r = focusTarget.minus(blockElapsed);
        return r.isNegative() ? Duration.ZERO : r;
    }

    public Duration breakRemaining() {
        if (breakPlanned == null) {
            return null;
        }
        Duration r = breakPlanned.minus(currentBreakElapsed);
        return r.isNegative() ? Duration.ZERO : r;
    }
}
