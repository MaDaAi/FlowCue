package app.flowcue.core.model;

public enum EndMusicBehavior {
    CONTINUE("Keep playing"),
    PAUSE("Pause music"),
    UNMANAGED("Leave music alone");

    private final String label;

    EndMusicBehavior(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}
