package app.flowcue.music;

import app.flowcue.core.model.BreakMusicBehavior;
import app.flowcue.core.model.EndMusicBehavior;
import app.flowcue.core.model.PlaybackPreference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static app.flowcue.music.MusicCoordinator.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class MusicCoordinatorTest {
    FakeMusicProvider fake;
    MutableClock clock;
    Map<String, SavedPlayback> mem;
    MusicCoordinator coord;
    final Device active = new Device("dev1", "Laptop", "Computer", true, false, 70);

    static final class MutableClock extends Clock {
        Instant now = Instant.parse("2026-01-01T10:00:00Z");

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @BeforeEach
    void setUp() {
        fake = new FakeMusicProvider();
        clock = new MutableClock();
        mem = new HashMap<>();
        PlaybackMemory memory = new PlaybackMemory() {
            @Override
            public void remember(SavedPlayback s) {
                mem.put(s.provider(), s);
            }

            @Override
            public Optional<SavedPlayback> recall(String p) {
                return Optional.ofNullable(mem.get(p));
            }
        };
        coord = new MusicCoordinator(fake, memory, clock);
    }

    MusicCoordinator.Preferences prefs(PlaybackPreference p) {
        return new MusicCoordinator.Preferences(p, null, "spotify:playlist:FALLBACK", "spotify:playlist:BREAK", null, 25);
    }

    @Test
    void keepsMusicThatIsAlreadyPlaying() {
        fake.state = new PlaybackState(true, FakeMusicProvider.track("1", "Song"), 1000, active, null, false, 70);
        var o = coord.onFocusStart(prefs(PlaybackPreference.SMART_RESUME));
        assertEquals(ALREADY_PLAYING, o.kind());
        assertFalse(fake.calls.stream().anyMatch(c -> c.startsWith("resume") || c.startsWith("play")));
        assertTrue(mem.containsKey("fake"), "context remembered");
    }

    @Test
    void resumesPausedPlayback() {
        fake.state = new PlaybackState(false, FakeMusicProvider.track("1", "Song"), 1000, active, null, false, 70);
        var o = coord.onFocusStart(prefs(PlaybackPreference.SMART_RESUME));
        assertEquals(STARTED, o.kind());
        assertTrue(fake.state.playing());
        assertTrue(fake.calls.contains("resume:null"), "active device -> no explicit device");
    }

    @Test
    void restoresRememberedContextWhenNothingIsLoaded() {
        mem.put("fake", new SavedPlayback("fake", "spotify:track:abc", "S", "A", "spotify:playlist:PL", 42_000L,
                "dev1", "Laptop", true, Instant.now()));
        fake.state = null;
        var o = coord.onFocusStart(prefs(PlaybackPreference.SMART_RESUME));
        assertEquals(RESTORED, o.kind());
        assertTrue(fake.calls.contains("playContext:spotify:playlist:PL:spotify:track:abc:42000:false:dev1"));
    }

    @Test
    void playsMostRecentTrackThenFallback() {
        fake.state = null;
        fake.recent.add(FakeMusicProvider.track("recent1", "Last"));
        assertEquals(STARTED, coord.onFocusStart(prefs(PlaybackPreference.SMART_RESUME)).kind());
        assertTrue(fake.calls.contains("playTrack:spotify:track:recent1:dev1"));

        fake.state = null;
        fake.recent.clear();
        fake.calls.clear();
        assertEquals(STARTED, coord.onFocusStart(prefs(PlaybackPreference.SMART_RESUME)).kind());
        assertTrue(fake.calls.stream().anyMatch(c -> c.startsWith("playContext:spotify:playlist:FALLBACK")));
    }

    @Test
    void usesPreferredDevice() {
        fake.state = null;
        fake.devices.add(new Device("dev2", "Phone", "Smartphone", false, false, 50));
        var p = new MusicCoordinator.Preferences(PlaybackPreference.FOCUS_PLAYLIST, "https://open.spotify.com/playlist/37i9dQZF1DX8Uebhn9wzrS?si=x",
                null, null, "dev2", 25);
        assertEquals(STARTED, coord.onFocusStart(p).kind());
        assertTrue(fake.calls.contains("playContext:spotify:playlist:37i9dQZF1DX8Uebhn9wzrS:null:null:false:dev2"));
    }

    @Test
    void noDeviceFailsWithClearReason() {
        fake.state = null;
        fake.devices.clear();
        var o = coord.onFocusStart(prefs(PlaybackPreference.SMART_RESUME));
        assertTrue(o.failed());
        assertEquals(MusicErrorReason.NO_DEVICE, o.reason());
        // user-fixable: next attempt is not suppressed
        fake.devices.add(new Device("dev1", "Laptop", "Computer", false, false, 70));
        assertFalse(coord.onFocusStart(prefs(PlaybackPreference.SMART_RESUME)).failed());
    }

    @Test
    void premiumRequiredStopsFallbackChain() {
        fake.state = new PlaybackState(false, FakeMusicProvider.track("1", "S"), 0, active, null, false, 70);
        fake.failAlways = null;
        fake.failNext = null;
        FakeMusicProvider f = fake;
        f.calls.clear();
        f.failAlways = new MusicException(MusicErrorReason.PREMIUM_REQUIRED);
        var o = coord.onFocusStart(prefs(PlaybackPreference.SMART_RESUME));
        assertEquals(MusicErrorReason.PREMIUM_REQUIRED, o.reason());
        assertEquals(1, f.calls.size(), "no further commands after a fatal error");
    }

    @Test
    void backoffSuppressesRepeatedFailedCommands() {
        fake.failAlways = new MusicException(MusicErrorReason.SERVICE);
        coord.onFocusStart(prefs(PlaybackPreference.SMART_RESUME));
        int callsAfterFirst = fake.calls.size();
        var second = coord.onFocusStart(prefs(PlaybackPreference.SMART_RESUME));
        assertTrue(second.failed());
        assertEquals(callsAfterFirst, fake.calls.size(), "suppressed, nothing sent");
        clock.now = clock.now.plus(Duration.ofSeconds(6));
        coord.onFocusStart(prefs(PlaybackPreference.SMART_RESUME));
        assertTrue(fake.calls.size() > callsAfterFirst);
    }

    @Test
    void rateLimitHonoursRetryAfter() {
        fake.failNext = new MusicException(MusicErrorReason.RATE_LIMITED, null, Duration.ofSeconds(120));
        coord.onFocusStart(prefs(PlaybackPreference.SMART_RESUME));
        assertEquals(clock.now.plusSeconds(120), coord.suppressedUntil());
    }

    @Test
    void breakPausesAndResumeRestores() {
        fake.state = new PlaybackState(true, FakeMusicProvider.track("1", "S"), 0, active, null, false, 70);
        assertEquals(PAUSED, coord.onBreakStart(BreakMusicBehavior.PAUSE, prefs(PlaybackPreference.SMART_RESUME)).kind());
        assertFalse(fake.state.playing());
        assertEquals(RESTORED, coord.onFocusResume(prefs(PlaybackPreference.SMART_RESUME)).kind());
        assertTrue(fake.state.playing());
    }

    @Test
    void breakDoesNotResumeMusicTheUserHadPaused() {
        fake.state = new PlaybackState(false, FakeMusicProvider.track("1", "S"), 0, active, null, false, 70);
        coord.onBreakStart(BreakMusicBehavior.PAUSE, prefs(PlaybackPreference.SMART_RESUME));
        coord.onFocusResume(prefs(PlaybackPreference.SMART_RESUME));
        assertFalse(fake.state.playing());
    }

    @Test
    void lowerVolumeAndRestore() {
        fake.state = new PlaybackState(true, FakeMusicProvider.track("1", "S"), 0, active, null, false, 80);
        assertEquals(CHANGED, coord.onBreakStart(BreakMusicBehavior.LOWER_VOLUME, prefs(PlaybackPreference.SMART_RESUME)).kind());
        assertEquals(25, fake.state.volumePercent());
        coord.onFocusResume(prefs(PlaybackPreference.SMART_RESUME));
        assertEquals(80, fake.state.volumePercent());
    }

    @Test
    void breakPlaylistThenBackToFocusContext() {
        fake.state = new PlaybackState(true, FakeMusicProvider.track("focusTrack", "S"), 5000, active,
                "spotify:playlist:FOCUS", false, 70);
        assertEquals(CHANGED, coord.onBreakStart(BreakMusicBehavior.BREAK_PLAYLIST, prefs(PlaybackPreference.SMART_RESUME)).kind());
        assertEquals("spotify:playlist:BREAK", fake.state.contextUri());
        coord.onFocusResume(prefs(PlaybackPreference.SMART_RESUME));
        assertEquals("spotify:playlist:FOCUS", fake.state.contextUri());
        assertEquals("spotify:track:focusTrack", fake.state.track().uri());
    }

    @Test
    void continueAndUnmanagedDoNothing() {
        fake.state = new PlaybackState(true, FakeMusicProvider.track("1", "S"), 0, active, null, false, 70);
        coord.onBreakStart(BreakMusicBehavior.CONTINUE, prefs(PlaybackPreference.SMART_RESUME));
        coord.onBreakStart(BreakMusicBehavior.UNMANAGED, prefs(PlaybackPreference.SMART_RESUME));
        assertTrue(fake.calls.isEmpty());
        assertEquals(SKIPPED, coord.onFocusStart(prefs(PlaybackPreference.UNMANAGED)).kind());
        assertTrue(fake.calls.isEmpty());
    }

    @Test
    void endSessionPauseOrContinue() {
        fake.state = new PlaybackState(true, FakeMusicProvider.track("1", "S"), 0, active, null, false, 70);
        coord.onSessionEnd(EndMusicBehavior.CONTINUE);
        assertTrue(fake.state.playing(), "default: stopping focus doesn't stop music");
        coord.onSessionEnd(EndMusicBehavior.PAUSE);
        assertFalse(fake.state.playing());
    }

    @Test
    void interruptionReportedOnce() {
        fake.state = new PlaybackState(true, FakeMusicProvider.track("1", "S"), 0, active, null, false, 70);
        coord.onFocusStart(prefs(PlaybackPreference.SMART_RESUME));
        assertFalse(coord.detectInterruption());
        fake.state = new PlaybackState(false, FakeMusicProvider.track("1", "S"), 0, active, null, false, 70);
        assertTrue(coord.detectInterruption());
        assertFalse(coord.detectInterruption(), "not repeated");
    }

    @Test
    void stateLessProviderUsesPlayCommand() {
        fake.caps = EnumSet.of(MusicCapability.RESUME, MusicCapability.PAUSE);
        fake.state = new PlaybackState(false, null, 0, null, null, false, null);
        assertEquals(STARTED, coord.onFocusStart(prefs(PlaybackPreference.SMART_RESUME)).kind());
        assertTrue(fake.calls.contains("resume:null"));
    }

    @Test
    void toggleOnlyProviderIsNeverToggledAutomatically() {
        fake.caps = EnumSet.of(MusicCapability.NEXT, MusicCapability.PREVIOUS);
        assertEquals(KEPT, coord.onFocusStart(prefs(PlaybackPreference.SMART_RESUME)).kind());
        assertEquals(KEPT, coord.onBreakStart(BreakMusicBehavior.PAUSE, prefs(PlaybackPreference.SMART_RESUME)).kind());
        assertEquals(KEPT, coord.onSessionEnd(EndMusicBehavior.PAUSE).kind());
        assertTrue(fake.calls.isEmpty());
    }

    @Test
    void noMusicProviderIsHarmless() {
        coord.setProvider(NoMusicProvider.INSTANCE);
        assertEquals(SKIPPED, coord.onFocusStart(prefs(PlaybackPreference.SMART_RESUME)).kind());
        assertFalse(coord.onBreakStart(BreakMusicBehavior.PAUSE, prefs(PlaybackPreference.SMART_RESUME)).failed());
        assertFalse(coord.onSessionEnd(EndMusicBehavior.PAUSE).failed());
    }

    @Test
    void sanitizerRejectsHostileMetadata() {
        TrackInfo t = new TrackInfo("spotify:track:1", "Name\u0000\u202Eevil\n", "A", null, "http://insecure/x.jpg", -5, "javascript:alert(1)");
        assertEquals("Nameevil", t.name());
        assertNull(t.artworkUrl());
        assertNull(t.externalUrl());
        assertEquals(0, t.durationMs());
        assertFalse(MetadataSanitizer.isSpotifyUri("spotify:track:../../x"));
        assertEquals("spotify:album:abc123", MetadataSanitizer.normalizeSpotifyUri("https://open.spotify.com/intl-de/album/abc123"));
        assertNull(MetadataSanitizer.normalizeSpotifyUri("https://evil.example/playlist/abc"));
    }
}
