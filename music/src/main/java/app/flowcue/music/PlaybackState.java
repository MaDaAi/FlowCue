package app.flowcue.music;

/**
 * Snapshot of what a provider reports as currently playing.
 *
 * @param track      may be null (e.g. ads, or private session)
 * @param contextUri playlist/album the track was played from, if any
 */
public record PlaybackState(boolean playing, TrackInfo track, long progressMs, Device device, String contextUri,
                            boolean shuffle, Integer volumePercent) {
}
