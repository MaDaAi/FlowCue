package app.flowcue.core.focus;

import java.time.Duration;

/** Events emitted by {@link FocusEngine}. Listeners are always called outside the engine lock. */
public sealed interface FocusEvent {

    enum Reason { USER, TIMER, SLEEP, RECOVERY, SCHEDULE }

    record StateChanged(FocusState from, FocusState to, Reason reason) implements FocusEvent {
    }

    /** A countdown or pomodoro focus block reached its target and no automatic action was configured. */
    record FocusTargetReached(Duration target) implements FocusEvent {
    }

    /** A timed break reached its planned length. */
    record BreakTimeUp(Duration planned, boolean autoResumed) implements FocusEvent {
    }

    record SuspensionDetected(Duration gap, SleepBehavior appliedBehavior) implements FocusEvent {
    }

    /** The wall clock jumped while monotonic time did not; elapsed time is unaffected. */
    record WallClockJump(Duration jump) implements FocusEvent {
    }

    record SessionFinished(SessionSummary summary) implements FocusEvent {
    }

    record PersistenceFailed(String operation, Exception error) implements FocusEvent {
    }
}
