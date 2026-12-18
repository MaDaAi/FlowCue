package app.flowcue.core.settings;

import app.flowcue.core.focus.SessionMode;
import app.flowcue.core.focus.SleepBehavior;
import app.flowcue.core.model.BreakMusicBehavior;
import app.flowcue.core.model.EndMusicBehavior;
import app.flowcue.core.model.PlaybackPreference;
import app.flowcue.core.model.RestrictionLevel;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * All user preferences. Stored as one JSON document so new settings can be added without a schema
 * migration; unknown keys from newer versions are ignored and missing keys take these defaults.
 * Never put secrets here: tokens live in the platform secret store.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public final class AppSettings implements Cloneable {
    // General
    public boolean onboardingComplete = false;
    public boolean launchAtStartup = false;
    public boolean startMinimized = false;
    public boolean minimizeToTray = true;
    public boolean recoverSessions = true;
    public Long defaultProfileId = null;
    public Long lastProfileId = null;
    public String lockInLabel = "Lock In";

    // Appearance
    public ThemeMode theme = ThemeMode.DARK;
    public String accentColor = "#A7E8BC";
    public boolean reducedMotion = false;
    public double fontScale = 1.0;

    // Music
    public String musicProvider = "none";
    public PlaybackPreference playback = PlaybackPreference.SMART_RESUME;
    public String fallbackPlaylistUri = null;
    public String breakPlaylistUri = null;
    public String preferredDeviceId = null;
    public BreakMusicBehavior breakMusic = BreakMusicBehavior.PAUSE;
    public EndMusicBehavior endMusic = EndMusicBehavior.CONTINUE;
    public int breakVolumePercent = 30;
    public boolean interruptionReminders = true;
    public String spotifyClientId = null;
    public int spotifyRedirectPort = 8765;
    public String localMusicFolder = null;
    public boolean localShuffle = false;
    public String systemMediaAppId = null;

    // Focus
    public SessionMode defaultMode = SessionMode.OPEN_ENDED;
    public int focusMinutes = 50;
    public int breakMinutes = 10;
    public boolean autoResume = false;
    public int pomodoroFocus = 25;
    public int pomodoroShortBreak = 5;
    public int pomodoroLongBreak = 15;
    public int pomodoroBlocks = 4;
    public boolean pomodoroAutoBreaks = true;
    public SleepBehavior sleepBehavior = SleepBehavior.PAUSE;
    public boolean intentionPrompt = false;
    public boolean activationSound = false;
    public boolean focusNotifications = true;
    public int longFocusReminderMinutes = 0;

    // Distractions
    public RestrictionLevel restrictionLevel = RestrictionLevel.MUSIC_ONLY;
    public boolean strictModeAcknowledged = false;
    public boolean matchBrowserTitles = false;

    // Desktop
    public boolean globalShortcuts = false;
    public Map<String, String> shortcuts = defaultShortcuts();
    public boolean widgetEnabled = false;
    public boolean widgetAlwaysOnTop = true;
    public double widgetOpacity = 0.92;
    public boolean widgetExpanded = false;
    public Double widgetX = null;
    public Double widgetY = null;
    public Double windowX = null;
    public Double windowY = null;
    public Double windowWidth = null;
    public Double windowHeight = null;
    public boolean windowMaximized = false;

    // Goals
    public boolean goalsEnabled = true;

    // Privacy
    public boolean telemetry = false; // there is no telemetry implementation; kept false and shown as such

    public static Map<String, String> defaultShortcuts() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("toggleFocus", "Ctrl+Alt+F");
        m.put("takeBreak", "Ctrl+Alt+B");
        m.put("endSession", "Ctrl+Alt+E");
        m.put("playPause", "Ctrl+Alt+P");
        m.put("toggleWidget", "Ctrl+Alt+W");
        m.put("openApp", "Ctrl+Alt+O");
        return m;
    }

    /** Clamps values loaded from disk into safe ranges. */
    public AppSettings sanitize() {
        focusMinutes = clamp(focusMinutes, 1, 720, 50);
        breakMinutes = clamp(breakMinutes, 1, 240, 10);
        pomodoroFocus = clamp(pomodoroFocus, 1, 240, 25);
        pomodoroShortBreak = clamp(pomodoroShortBreak, 1, 120, 5);
        pomodoroLongBreak = clamp(pomodoroLongBreak, 1, 240, 15);
        pomodoroBlocks = clamp(pomodoroBlocks, 1, 12, 4);
        breakVolumePercent = clamp(breakVolumePercent, 0, 100, 30);
        spotifyRedirectPort = clamp(spotifyRedirectPort, 1024, 65535, 8765);
        longFocusReminderMinutes = clamp(longFocusReminderMinutes, 0, 600, 0);
        if (!(fontScale >= 0.8 && fontScale <= 1.6)) {
            fontScale = 1.0;
        }
        if (!(widgetOpacity >= 0.3 && widgetOpacity <= 1.0)) {
            widgetOpacity = 0.92;
        }
        if (accentColor == null || !accentColor.matches("#[0-9a-fA-F]{6}")) {
            accentColor = "#A7E8BC";
        }
        if (lockInLabel == null || lockInLabel.isBlank() || lockInLabel.length() > 24) {
            lockInLabel = "Lock In";
        }
        if (theme == null) {
            theme = ThemeMode.DARK;
        }
        if (playback == null) {
            playback = PlaybackPreference.SMART_RESUME;
        }
        if (breakMusic == null) {
            breakMusic = BreakMusicBehavior.PAUSE;
        }
        if (endMusic == null) {
            endMusic = EndMusicBehavior.CONTINUE;
        }
        if (defaultMode == null) {
            defaultMode = SessionMode.OPEN_ENDED;
        }
        if (sleepBehavior == null) {
            sleepBehavior = SleepBehavior.PAUSE;
        }
        if (restrictionLevel == null) {
            restrictionLevel = RestrictionLevel.MUSIC_ONLY;
        }
        if (restrictionLevel == RestrictionLevel.STRICT && !strictModeAcknowledged) {
            restrictionLevel = RestrictionLevel.GENTLE;
        }
        if (shortcuts == null) {
            shortcuts = defaultShortcuts();
        }
        if (musicProvider == null) {
            musicProvider = "none";
        }
        if (spotifyClientId != null && !spotifyClientId.matches("[0-9a-zA-Z]{16,64}")) {
            spotifyClientId = null;
        }
        telemetry = false;
        return this;
    }

    private static int clamp(int v, int min, int max, int fallback) {
        return v < min || v > max ? fallback : v;
    }

    @Override
    public AppSettings clone() {
        try {
            AppSettings c = (AppSettings) super.clone();
            c.shortcuts = new LinkedHashMap<>(shortcuts == null ? defaultShortcuts() : shortcuts);
            return c;
        } catch (CloneNotSupportedException e) {
            throw new AssertionError(e);
        }
    }
}
