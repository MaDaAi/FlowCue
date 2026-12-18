package app.flowcue.music;

import app.flowcue.core.model.BreakMusicBehavior;
import app.flowcue.core.model.EndMusicBehavior;
import app.flowcue.core.model.PlaybackPreference;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Applies the user's music preferences at focus transitions. Every method returns an
 * {@link Outcome} instead of throwing, because music must never block or break a focus session.
 *
 * <p>Failed commands are not retried in a loop: after a failure the same operation is suppressed
 * for a backoff period (longer for rate limits), so FlowCue never hammers a provider.
 * Not thread-safe by itself; the app calls it from one background music thread.
 */
public final class MusicCoordinator {
    private static final Logger LOG = Logger.getLogger(MusicCoordinator.class.getName());
    private static final Duration BASE_BACKOFF = Duration.ofSeconds(5);
    private static final Duration MAX_BACKOFF = Duration.ofMinutes(5);

    public enum Kind { STARTED, ALREADY_PLAYING, KEPT, PAUSED, RESTORED, CHANGED, SKIPPED, FAILED }

    public record Outcome(Kind kind, String message, MusicErrorReason reason) {
        static Outcome ok(Kind k, String m) {
            return new Outcome(k, m, null);
        }

        static Outcome fail(MusicErrorReason r) {
            return new Outcome(Kind.FAILED, r.userMessage(), r);
        }

        public boolean failed() {
            return kind == Kind.FAILED;
        }
    }

    /** Everything the coordinator needs to decide; snapshot of settings + active profile. */
    public record Preferences(PlaybackPreference playback, String focusPlaylistUri, String fallbackPlaylistUri,
                              String breakPlaylistUri, String preferredDeviceId, int breakVolumePercent) {
    }

    private final PlaybackMemory memory;
    private final Clock clock;
    private MusicProvider provider;

    private Instant suppressedUntil = Instant.MIN;
    private int consecutiveFailures;

    // what we changed at break start, so resume can undo exactly that
    private BreakMusicBehavior appliedBreak;
    private boolean pausedByUs;
    private Integer volumeBeforeBreak;
    private SavedPlayback beforeBreak;

    // interruption detection
    private boolean lastKnownPlaying;
    private boolean interruptionReported;

    public MusicCoordinator(MusicProvider provider, PlaybackMemory memory, Clock clock) {
        this.provider = Objects.requireNonNull(provider);
        this.memory = Objects.requireNonNull(memory);
        this.clock = Objects.requireNonNull(clock);
    }

    public synchronized void setProvider(MusicProvider p) {
        this.provider = Objects.requireNonNull(p);
        resetBackoff();
        appliedBreak = null;
    }

    public synchronized MusicProvider provider() {
        return provider;
    }

    // ------------------------------------------------------------------ focus start

    public synchronized Outcome onFocusStart(Preferences prefs) {
        appliedBreak = null;
        interruptionReported = false;
        if (prefs.playback() == PlaybackPreference.UNMANAGED || provider instanceof NoMusicProvider) {
            return Outcome.ok(Kind.SKIPPED, "Music isn't managed");
        }
        Optional<Outcome> blocked = checkBackoff();
        if (blocked.isPresent()) {
            return blocked.get();
        }
        try {
            Outcome o = startMusic(prefs);
            succeeded();
            lastKnownPlaying = o.kind() != Kind.SKIPPED;
            return o;
        } catch (MusicException e) {
            return failed(e);
        }
    }

    private Outcome startMusic(Preferences prefs) throws MusicException {
        boolean canRead = provider.supports(MusicCapability.PLAYBACK_STATE);
        Optional<PlaybackState> state = canRead ? provider.playbackState() : Optional.empty();
        state.ifPresent(this::rememberState);
        boolean playing = state.map(PlaybackState::playing).orElse(false);
        String focusPlaylist = MetadataSanitizer.normalizeSpotifyUri(prefs.focusPlaylistUri());

        switch (prefs.playback()) {
            case CONTINUE_CURRENT -> {
                if (!canRead) {
                    return Outcome.ok(Kind.KEPT, "Music left as it is");
                }
                return playing ? Outcome.ok(Kind.ALREADY_PLAYING, describe(state.get()))
                        : Outcome.ok(Kind.SKIPPED, "Nothing is playing");
            }
            case FOCUS_PLAYLIST, SHUFFLE_FOCUS_PLAYLIST -> {
                if (focusPlaylist == null) {
                    throw new MusicException(MusicErrorReason.NO_CONTEXT, "no focus playlist set");
                }
                provider.playContext(focusPlaylist, null, null,
                        prefs.playback() == PlaybackPreference.SHUFFLE_FOCUS_PLAYLIST, device(prefs, state));
                return Outcome.ok(Kind.STARTED, "Playing your focus playlist");
            }
            case RESUME_PAUSED -> {
                if (playing) {
                    return Outcome.ok(Kind.ALREADY_PLAYING, describe(state.get()));
                }
                if (canRead && state.isEmpty()) {
                    throw new MusicException(MusicErrorReason.NO_CONTEXT);
                }
                provider.resume(device(prefs, state));
                return Outcome.ok(Kind.STARTED, "Resumed your music");
            }
            case RESUME_LAST_CONTEXT -> {
                if (playing) {
                    return Outcome.ok(Kind.ALREADY_PLAYING, describe(state.get()));
                }
                if (restoreSaved(prefs, state, true)) {
                    return Outcome.ok(Kind.RESTORED, "Resumed your last playlist");
                }
                throw new MusicException(MusicErrorReason.NO_CONTEXT);
            }
            default -> {
                return smartResume(prefs, state, focusPlaylist);
            }
        }
    }

    /**
     * Default behaviour: keep current music, resume paused music, restore the last remembered
     * context, play the most recent track, then the fallback playlist.
     */
    private Outcome smartResume(Preferences prefs, Optional<PlaybackState> state, String focusPlaylist)
            throws MusicException {
        boolean canRead = provider.supports(MusicCapability.PLAYBACK_STATE);
        if (!canRead) {
            if (!provider.supports(MusicCapability.RESUME)) {
                return Outcome.ok(Kind.KEPT, provider.displayName()
                        + " can't start music by itself. Press play in your music app.");
            }
            provider.resume(null);
            return Outcome.ok(Kind.STARTED, "Sent play to your media app");
        }
        if (state.isPresent() && state.get().playing()) {
            return Outcome.ok(Kind.ALREADY_PLAYING, describe(state.get()));
        }
        MusicException last = null;
        if (state.isPresent() && state.get().track() != null) {
            try {
                provider.resume(device(prefs, state));
                return Outcome.ok(Kind.STARTED, "Resumed " + describe(state.get()));
            } catch (MusicException e) {
                if (isFatal(e)) {
                    throw e;
                }
                last = e;
            }
        }
        try {
            if (restoreSaved(prefs, state, false)) {
                return Outcome.ok(Kind.RESTORED, "Picked up where you left off");
            }
        } catch (MusicException e) {
            if (isFatal(e)) {
                throw e;
            }
            last = e;
        }
        if (provider.supports(MusicCapability.RECENTLY_PLAYED)) {
            try {
                List<TrackInfo> recent = provider.recentlyPlayed(1);
                if (!recent.isEmpty() && MetadataSanitizer.isSpotifyUri(recent.get(0).uri())) {
                    // Recently-played history has no playback position, so this starts the track from the top.
                    provider.playTrack(recent.get(0).uri(), null, device(prefs, state));
                    return Outcome.ok(Kind.STARTED, "Playing your most recent track, " + recent.get(0).name());
                }
            } catch (MusicException e) {
                if (isFatal(e)) {
                    throw e;
                }
                last = e;
            }
        }
        String fallback = focusPlaylist != null ? focusPlaylist
                : MetadataSanitizer.normalizeSpotifyUri(prefs.fallbackPlaylistUri());
        if (fallback != null) {
            provider.playContext(fallback, null, null, false, device(prefs, state));
            return Outcome.ok(Kind.STARTED, "Playing your fallback playlist");
        }
        throw last != null ? last : new MusicException(MusicErrorReason.NO_CONTEXT);
    }

    private boolean restoreSaved(Preferences prefs, Optional<PlaybackState> state, boolean contextOnly)
            throws MusicException {
        Optional<SavedPlayback> saved = memory.recall(provider.id());
        if (saved.isEmpty()) {
            return false;
        }
        SavedPlayback s = saved.get();
        String dev = device(prefs, state);
        if (s.contextUri() != null && MetadataSanitizer.isSpotifyUri(s.contextUri())) {
            String offset = MetadataSanitizer.isSpotifyUri(s.trackUri()) ? s.trackUri() : null;
            provider.playContext(s.contextUri(), offset, offset == null ? null : s.positionMs(), false, dev);
            return true;
        }
        if (!contextOnly && MetadataSanitizer.isSpotifyUri(s.trackUri())) {
            provider.playTrack(s.trackUri(), s.positionMs(), dev);
            return true;
        }
        return false;
    }

    /** Picks a device only when nothing is active: preferred device if available, else the first usable one. */
    private String device(Preferences prefs, Optional<PlaybackState> state) throws MusicException {
        if (state.isPresent() && state.get().device() != null && state.get().device().active()) {
            return null;
        }
        if (!provider.supports(MusicCapability.DEVICE_SELECTION)) {
            return null;
        }
        List<Device> devices = provider.devices();
        if (devices.isEmpty()) {
            throw new MusicException(MusicErrorReason.NO_DEVICE);
        }
        Optional<Device> preferred = devices.stream()
                .filter(d -> !d.restricted() && d.id() != null && d.id().equals(prefs.preferredDeviceId())).findFirst();
        return preferred.or(() -> devices.stream().filter(d -> !d.restricted() && d.id() != null).findFirst())
                .map(Device::id).orElseThrow(() -> new MusicException(MusicErrorReason.NO_DEVICE, "all devices restricted"));
    }

    // ------------------------------------------------------------------ breaks

    public synchronized Outcome onBreakStart(BreakMusicBehavior behavior, Preferences prefs) {
        appliedBreak = null;
        pausedByUs = false;
        volumeBeforeBreak = null;
        beforeBreak = null;
        if (behavior == BreakMusicBehavior.UNMANAGED || behavior == BreakMusicBehavior.CONTINUE
                || provider instanceof NoMusicProvider) {
            return Outcome.ok(Kind.KEPT, behavior == BreakMusicBehavior.CONTINUE ? "Music keeps playing" : "Music left alone");
        }
        if (!provider.supports(MusicCapability.PAUSE)) {
            return Outcome.ok(Kind.KEPT, provider.displayName() + " can't pause automatically");
        }
        Optional<Outcome> blocked = checkBackoff();
        if (blocked.isPresent()) {
            return blocked.get();
        }
        try {
            Optional<PlaybackState> state = provider.supports(MusicCapability.PLAYBACK_STATE)
                    ? provider.playbackState() : Optional.empty();
            state.ifPresent(s -> {
                rememberState(s);
                beforeBreak = SavedPlayback.of(provider.id(), s, clock.instant());
            });
            boolean playing = state.map(PlaybackState::playing).orElse(!provider.supports(MusicCapability.PLAYBACK_STATE));
            Outcome o;
            switch (behavior) {
                case PAUSE -> {
                    if (playing) {
                        provider.pause();
                        pausedByUs = true;
                        o = Outcome.ok(Kind.PAUSED, "Music paused for your break");
                    } else {
                        o = Outcome.ok(Kind.KEPT, "Music was already paused");
                    }
                }
                case LOWER_VOLUME -> {
                    if (provider.supports(MusicCapability.VOLUME) && state.isPresent()
                            && state.get().volumePercent() != null) {
                        volumeBeforeBreak = state.get().volumePercent();
                        provider.setVolume(Math.min(volumeBeforeBreak, prefs.breakVolumePercent()));
                        o = Outcome.ok(Kind.CHANGED, "Volume lowered for your break");
                    } else if (playing) {
                        provider.pause();
                        pausedByUs = true;
                        o = Outcome.ok(Kind.PAUSED, "This device can't change volume, so music was paused");
                    } else {
                        o = Outcome.ok(Kind.KEPT, "Music was already paused");
                    }
                }
                case BREAK_PLAYLIST -> {
                    String uri = MetadataSanitizer.normalizeSpotifyUri(prefs.breakPlaylistUri());
                    if (uri == null || !provider.supports(MusicCapability.PLAY_CONTEXT)) {
                        if (playing) {
                            provider.pause();
                            pausedByUs = true;
                        }
                        o = Outcome.ok(Kind.PAUSED, "No break playlist set, so music was paused");
                    } else {
                        provider.playContext(uri, null, null, false, null);
                        o = Outcome.ok(Kind.CHANGED, "Playing your break playlist");
                    }
                }
                default -> o = Outcome.ok(Kind.KEPT, "Music left alone");
            }
            appliedBreak = behavior;
            succeeded();
            return o;
        } catch (MusicException e) {
            return failed(e);
        }
    }

    /** Undoes exactly what {@link #onBreakStart} changed. */
    public synchronized Outcome onFocusResume(Preferences prefs) {
        BreakMusicBehavior applied = appliedBreak;
        appliedBreak = null;
        interruptionReported = false;
        if (applied == null) {
            return Outcome.ok(Kind.KEPT, "Music unchanged");
        }
        Optional<Outcome> blocked = checkBackoff();
        if (blocked.isPresent()) {
            return blocked.get();
        }
        try {
            Outcome o;
            if (volumeBeforeBreak != null) {
                provider.setVolume(volumeBeforeBreak);
                o = Outcome.ok(Kind.RESTORED, "Volume restored");
            } else if (applied == BreakMusicBehavior.BREAK_PLAYLIST && !pausedByUs && beforeBreak != null
                    && beforeBreak.contextUri() != null && MetadataSanitizer.isSpotifyUri(beforeBreak.contextUri())) {
                String offset = MetadataSanitizer.isSpotifyUri(beforeBreak.trackUri()) ? beforeBreak.trackUri() : null;
                provider.playContext(beforeBreak.contextUri(), offset, offset == null ? null : beforeBreak.positionMs(),
                        false, null);
                o = Outcome.ok(Kind.RESTORED, "Back to your focus music");
            } else if (pausedByUs) {
                provider.resume(null);
                o = Outcome.ok(Kind.RESTORED, "Music resumed");
            } else if (applied == BreakMusicBehavior.BREAK_PLAYLIST) {
                o = onFocusStartInternal(prefs);
            } else {
                o = Outcome.ok(Kind.KEPT, "Music unchanged");
            }
            pausedByUs = false;
            volumeBeforeBreak = null;
            lastKnownPlaying = true;
            succeeded();
            return o;
        } catch (MusicException e) {
            return failed(e);
        }
    }

    private Outcome onFocusStartInternal(Preferences prefs) throws MusicException {
        return startMusic(prefs);
    }

    public synchronized Outcome onSessionEnd(EndMusicBehavior behavior) {
        BreakMusicBehavior applied = appliedBreak;
        appliedBreak = null;
        lastKnownPlaying = false;
        if (provider instanceof NoMusicProvider || behavior == EndMusicBehavior.UNMANAGED) {
            return Outcome.ok(Kind.KEPT, "Music left alone");
        }
        try {
            Optional<PlaybackState> state = provider.supports(MusicCapability.PLAYBACK_STATE)
                    ? provider.playbackState() : Optional.empty();
            state.ifPresent(this::rememberState);
            if (behavior == EndMusicBehavior.PAUSE && provider.supports(MusicCapability.PAUSE)) {
                boolean playing = state.map(PlaybackState::playing).orElse(true);
                if (playing && !(applied == BreakMusicBehavior.PAUSE && pausedByUs)) {
                    provider.pause();
                }
                pausedByUs = false;
                return Outcome.ok(Kind.PAUSED, "Music paused");
            }
            if (volumeBeforeBreak != null) {
                provider.setVolume(volumeBeforeBreak);
                volumeBeforeBreak = null;
            }
            pausedByUs = false;
            return Outcome.ok(Kind.KEPT, "Music keeps playing");
        } catch (MusicException e) {
            return failed(e);
        }
    }

    // ------------------------------------------------------------------ interruption detection

    /**
     * Polled during focus. Returns true exactly once when music that was playing stops without
     * FlowCue having paused it, so the UI can show one gentle reminder.
     */
    public synchronized boolean detectInterruption() {
        if (!provider.supports(MusicCapability.PLAYBACK_STATE) || appliedBreak != null
                || checkBackoff().isPresent()) {
            return false;
        }
        try {
            Optional<PlaybackState> s = provider.playbackState();
            boolean playing = s.map(PlaybackState::playing).orElse(false);
            s.ifPresent(this::rememberState);
            succeeded();
            if (playing) {
                lastKnownPlaying = true;
                interruptionReported = false;
                return false;
            }
            if (lastKnownPlaying && !interruptionReported) {
                interruptionReported = true;
                lastKnownPlaying = false;
                return true;
            }
            return false;
        } catch (MusicException e) {
            failed(e);
            return false;
        }
    }

    // ------------------------------------------------------------------ helpers

    private void rememberState(PlaybackState s) {
        if (s.track() == null) {
            return;
        }
        try {
            memory.remember(SavedPlayback.of(provider.id(), s, clock.instant()));
        } catch (RuntimeException e) {
            LOG.log(Level.FINE, "Could not remember playback context", e);
        }
    }

    private static String describe(PlaybackState s) {
        if (s.track() == null) {
            return "your music";
        }
        return s.track().name() + (s.track().artists() == null ? "" : " by " + s.track().artists());
    }

    private static boolean isFatal(MusicException e) {
        return switch (e.reason()) {
            case NOT_CONNECTED, NEEDS_SETUP, MEDIA_BRIDGE_MISSING, AUTH_EXPIRED, REVOKED, PREMIUM_REQUIRED, NOT_ALLOWLISTED,
                 RATE_LIMITED, QUOTA_EXCEEDED, NETWORK -> true;
            default -> false;
        };
    }

    private Optional<Outcome> checkBackoff() {
        if (clock.instant().isBefore(suppressedUntil)) {
            return Optional.of(new Outcome(Kind.FAILED,
                    "Music paused its retries for a moment after an error. Focus continues.", MusicErrorReason.RATE_LIMITED));
        }
        return Optional.empty();
    }

    private void succeeded() {
        consecutiveFailures = 0;
        suppressedUntil = Instant.MIN;
    }

    private void resetBackoff() {
        succeeded();
    }

    private Outcome failed(MusicException e) {
        consecutiveFailures++;
        Duration wait;
        if (e.retryAfter() != null) {
            wait = e.retryAfter();
        } else if (e.reason() == MusicErrorReason.NO_DEVICE || e.reason() == MusicErrorReason.NO_CONTEXT
                || e.reason() == MusicErrorReason.UNSUPPORTED) {
            wait = Duration.ZERO; // user-fixable, don't block their next attempt
        } else {
            long factor = 1L << Math.min(consecutiveFailures - 1, 6);
            wait = BASE_BACKOFF.multipliedBy(factor);
            if (wait.compareTo(MAX_BACKOFF) > 0) {
                wait = MAX_BACKOFF;
            }
        }
        suppressedUntil = clock.instant().plus(wait);
        LOG.log(Level.INFO, "Music operation failed: " + e.reason());
        return Outcome.fail(e.reason());
    }

    /** For tests and diagnostics. */
    public synchronized Instant suppressedUntil() {
        return suppressedUntil;
    }
}
