package app.flowcue.music;

import java.util.Optional;

/** Local storage for the last known playback context (implemented by the app over SQLite). */
public interface PlaybackMemory {
    void remember(SavedPlayback saved);

    Optional<SavedPlayback> recall(String provider);

    PlaybackMemory NONE = new PlaybackMemory() {
        @Override
        public void remember(SavedPlayback saved) {
        }

        @Override
        public Optional<SavedPlayback> recall(String provider) {
            return Optional.empty();
        }
    };
}
