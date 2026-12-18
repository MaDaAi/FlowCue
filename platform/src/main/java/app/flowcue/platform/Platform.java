package app.flowcue.platform;

import app.flowcue.core.distraction.DistractionMatcher.Foreground;

import java.util.Optional;
import java.util.Set;

/** Operating-system integration. Unsupported features are reported, never faked. */
public interface Platform {
    enum Feature { FOREGROUND_APP, MINIMIZE_WINDOW, GLOBAL_HOTKEYS, LAUNCH_AT_STARTUP, MEDIA_KEYS, MEDIA_SESSIONS,
        SECURE_CREDENTIALS, TRAY }

    String name();

    Set<Feature> features();

    default boolean supports(Feature f) {
        return features().contains(f);
    }

    /** Process name (e.g. "discord.exe") and title of the foreground window. Title is never stored. */
    Optional<Foreground> foreground();

    /** Minimizes the current foreground window if it still belongs to {@code processName}. */
    boolean minimizeForeground(String processName);

    GlobalHotkeys hotkeys();

    StartupManager startup();

    /** Sends a media key (play/pause, next, previous) to whichever app owns media playback. */
    boolean sendMediaKey(MediaKey key);

    enum MediaKey { PLAY_PAUSE, NEXT, PREVIOUS }
}
