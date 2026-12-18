package app.flowcue.core.model;

public enum BreakMusicBehavior {
    PAUSE("Pause music"),
    CONTINUE("Keep playing"),
    LOWER_VOLUME("Lower the volume"),
    BREAK_PLAYLIST("Switch to a break playlist"),
    UNMANAGED("Leave music alone");

    private final String label;

    BreakMusicBehavior(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}
