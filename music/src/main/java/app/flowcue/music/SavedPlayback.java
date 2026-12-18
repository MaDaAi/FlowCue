package app.flowcue.music;

import java.time.Instant;

/** Last known playback context remembered locally, used to restore music. */
public record SavedPlayback(String provider, String trackUri, String trackName, String artist, String contextUri,
                            Long positionMs, String deviceId, String deviceName, boolean wasPlaying, Instant savedAt) {
    public static SavedPlayback of(String provider, PlaybackState s, Instant now) {
        TrackInfo t = s.track();
        return new SavedPlayback(provider, t == null ? null : t.uri(), t == null ? null : t.name(),
                t == null ? null : t.artists(), s.contextUri(), s.progressMs(),
                s.device() == null ? null : s.device().id(), s.device() == null ? null : s.device().name(),
                s.playing(), now);
    }
}
