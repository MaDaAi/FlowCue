package app.flowcue.core.focus;

/** The three user-facing focus states. */
public enum FocusState {
    OFF("Off"),
    FOCUS("Focusing"),
    BREAK("On a break");

    private final String label;

    FocusState(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
