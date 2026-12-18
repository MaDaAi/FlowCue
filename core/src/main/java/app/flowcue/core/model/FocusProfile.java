package app.flowcue.core.model;

import app.flowcue.core.focus.SessionMode;

/**
 * Reusable focus configuration. Durations are in minutes.
 *
 * @param musicProvider provider id ("spotify", "system", "local") or null for the app default
 */
public record FocusProfile(long id, String name, String musicProvider, String playlistUri,
                           PlaybackPreference playback, SessionMode mode, int focusMinutes, int breakMinutes,
                           BreakMusicBehavior breakMusic, RestrictionLevel restriction, Long projectId,
                           boolean autoResume, boolean isDefault, boolean builtIn) {
    public FocusProfile {
        name = Validation.requireName(name, "Profile name", 60);
        playlistUri = Validation.optionalText(playlistUri, 300);
        if (playback == null) {
            playback = PlaybackPreference.SMART_RESUME;
        }
        if (mode == null) {
            mode = SessionMode.OPEN_ENDED;
        }
        if (breakMusic == null) {
            breakMusic = BreakMusicBehavior.PAUSE;
        }
        if (restriction == null) {
            restriction = RestrictionLevel.MUSIC_ONLY;
        }
        if (focusMinutes < 1 || focusMinutes > 720) {
            throw new IllegalArgumentException("Focus minutes must be between 1 and 720");
        }
        if (breakMinutes < 1 || breakMinutes > 240) {
            throw new IllegalArgumentException("Break minutes must be between 1 and 240");
        }
    }

    public FocusProfile withId(long newId) {
        return new FocusProfile(newId, name, musicProvider, playlistUri, playback, mode, focusMinutes, breakMinutes,
                breakMusic, restriction, projectId, autoResume, isDefault, builtIn);
    }

    public FocusProfile withDefault(boolean value) {
        return new FocusProfile(id, name, musicProvider, playlistUri, playback, mode, focusMinutes, breakMinutes,
                breakMusic, restriction, projectId, autoResume, value, builtIn);
    }

    public FocusProfile copyNamed(String newName) {
        return new FocusProfile(0, newName, musicProvider, playlistUri, playback, mode, focusMinutes, breakMinutes,
                breakMusic, restriction, projectId, autoResume, false, false);
    }

    @Override
    public String toString() {
        return name;
    }
}
