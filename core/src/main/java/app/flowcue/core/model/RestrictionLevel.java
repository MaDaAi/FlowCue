package app.flowcue.core.model;

public enum RestrictionLevel {
    MUSIC_ONLY("Level 1 - Music-only focus", "Music and time tracking only. Nothing is restricted."),
    GENTLE("Level 2 - Gentle focus", "Shows a dismissible reminder when a listed app or site is in front."),
    STRICT("Level 3 - Strict focus", "Minimizes listed apps when they come to the front during focus. Never closes them.");

    private final String label;
    private final String description;

    RestrictionLevel(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public String description() {
        return description;
    }

    @Override
    public String toString() {
        return label;
    }
}
