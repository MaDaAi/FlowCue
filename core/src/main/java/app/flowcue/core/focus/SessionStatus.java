package app.flowcue.core.focus;

public enum SessionStatus {
    /** The user ended an open-ended session, or a timed session reached its target. */
    COMPLETED,
    /** A timed session was ended before reaching its target. */
    ENDED_EARLY,
    /** The session ended because of a crash, shutdown or sleep policy. */
    INTERRUPTED
}
