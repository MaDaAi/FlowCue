package app.flowcue.core.focus;

/** What happens to an active session when the computer sleeps or the process is suspended. */
public enum SleepBehavior {
    PAUSE("Exclude sleep time (pause)"),
    END("End the session"),
    COUNT("Keep counting");

    private final String label;

    SleepBehavior(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}
