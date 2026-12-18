package app.flowcue.core.focus;

public enum SessionMode {
    OPEN_ENDED("Open-ended"),
    COUNTDOWN("Countdown"),
    POMODORO("Pomodoro");

    private final String label;

    SessionMode(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    @Override
    public String toString() {
        return label;
    }
}
