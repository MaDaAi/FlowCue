package app.flowcue.core.model;

/** What FlowCue does with music when focus starts. */
public enum PlaybackPreference {
    SMART_RESUME("Smart resume (keep playing, resume, last track, then fallback)"),
    RESUME_PAUSED("Resume paused playback only"),
    RESUME_LAST_CONTEXT("Resume last playlist or album"),
    FOCUS_PLAYLIST("Play my focus playlist"),
    SHUFFLE_FOCUS_PLAYLIST("Shuffle my focus playlist"),
    CONTINUE_CURRENT("Continue whatever is playing"),
    UNMANAGED("Don't manage music");

    private final String label;

    PlaybackPreference(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}
