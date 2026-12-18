package app.flowcue.music;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * A source of music FlowCue can control. Providers declare what they support through
 * {@link #capabilities()}; unsupported operations throw {@link MusicException} with
 * {@link MusicErrorReason#UNSUPPORTED}. Methods may block on I/O and must not be called on the
 * JavaFX application thread.
 */
public interface MusicProvider {
    String id();

    String displayName();

    Set<MusicCapability> capabilities();

    ConnectionStatus status();

    default boolean supports(MusicCapability c) {
        return capabilities().contains(c);
    }

    /** Empty when nothing is loaded/known; providers without state reading always return empty. */
    default Optional<PlaybackState> playbackState() throws MusicException {
        throw unsupported();
    }

    /** Resumes the current playback, optionally on a specific device. */
    default void resume(String deviceId) throws MusicException {
        throw unsupported();
    }

    default void pause() throws MusicException {
        throw unsupported();
    }

    default void next() throws MusicException {
        throw unsupported();
    }

    default void previous() throws MusicException {
        throw unsupported();
    }

    default void seek(long positionMs) throws MusicException {
        throw unsupported();
    }

    default void setVolume(int percent) throws MusicException {
        throw unsupported();
    }

    default List<Device> devices() throws MusicException {
        throw unsupported();
    }

    default void playContext(String contextUri, String offsetTrackUri, Long positionMs, boolean shuffle,
                             String deviceId) throws MusicException {
        throw unsupported();
    }

    default void playTrack(String trackUri, Long positionMs, String deviceId) throws MusicException {
        throw unsupported();
    }

    default List<TrackInfo> recentlyPlayed(int limit) throws MusicException {
        throw unsupported();
    }

    default List<PlaylistInfo> playlists() throws MusicException {
        throw unsupported();
    }

    /** Toggle play/pause, for providers that cannot read state. */
    default void togglePlayPause() throws MusicException {
        Optional<PlaybackState> s = playbackState();
        if (s.isPresent() && s.get().playing()) {
            pause();
        } else {
            resume(null);
        }
    }

    /** Called when the app shuts down. */
    default void close() {
    }

    static MusicException unsupported() {
        return new MusicException(MusicErrorReason.UNSUPPORTED);
    }
}
