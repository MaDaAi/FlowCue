package app.flowcue.app.service;

import app.flowcue.music.ConnectionStatus;
import app.flowcue.music.MusicCapability;
import app.flowcue.music.MusicErrorReason;
import app.flowcue.music.MusicException;
import app.flowcue.music.MusicProvider;
import app.flowcue.music.PlaybackMemory;
import app.flowcue.music.PlaybackState;
import app.flowcue.music.SavedPlayback;
import app.flowcue.music.TrackInfo;
import javafx.application.Platform;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.util.Duration;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Plays the user's own audio files with JavaFX Media (MP3, AAC/M4A, WAV, AIFF; no extra codecs
 * or external binaries). Remembers the last track and position so focus can resume it.
 */
public final class LocalAudioProvider implements MusicProvider {
    private static final Set<String> EXTENSIONS = Set.of("mp3", "m4a", "aac", "wav", "aif", "aiff");
    private static final int MAX_FILES = 5000;

    private final PlaybackMemory memory;
    private final List<Path> playlist = new ArrayList<>();
    private Path folder;
    private boolean shuffle;
    private int index = -1;
    private MediaPlayer player;
    private int volume = 80;

    public LocalAudioProvider(PlaybackMemory memory) {
        this.memory = memory;
    }

    @Override
    public String id() {
        return "local";
    }

    @Override
    public String displayName() {
        return "Local audio files";
    }

    @Override
    public Set<MusicCapability> capabilities() {
        return EnumSet.of(MusicCapability.CONNECTION_STATUS, MusicCapability.PLAYBACK_STATE, MusicCapability.RESUME,
                MusicCapability.PAUSE, MusicCapability.NEXT, MusicCapability.PREVIOUS, MusicCapability.SEEK,
                MusicCapability.VOLUME, MusicCapability.TRACK_METADATA);
    }

    @Override
    public synchronized ConnectionStatus status() {
        if (folder == null) {
            return new ConnectionStatus(ConnectionStatus.State.NEEDS_SETUP, "Choose a music folder");
        }
        if (playlist.isEmpty()) {
            return new ConnectionStatus(ConnectionStatus.State.ERROR, "No supported audio files (MP3, M4A, WAV, AIFF) in that folder");
        }
        return ConnectionStatus.connected(playlist.size() + " tracks in " + folder.getFileName());
    }

    /** Scans a folder (up to three levels deep). Runs on the caller's (background) thread. */
    public synchronized int setFolder(Path dir, boolean shuffleOn) throws IOException {
        stopPlayer();
        playlist.clear();
        index = -1;
        folder = dir;
        shuffle = shuffleOn;
        if (dir == null || !Files.isDirectory(dir)) {
            folder = null;
            return 0;
        }
        try (Stream<Path> s = Files.walk(dir, 3)) {
            s.filter(Files::isRegularFile).filter(p -> EXTENSIONS.contains(ext(p))).limit(MAX_FILES)
                    .sorted().forEach(playlist::add);
        }
        if (shuffle) {
            Collections.shuffle(playlist, new Random());
        }
        return playlist.size();
    }

    public synchronized void setShuffle(boolean on) {
        shuffle = on;
    }

    private static String ext(Path p) {
        String n = p.getFileName().toString();
        int i = n.lastIndexOf('.');
        return i < 0 ? "" : n.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    private static <T> T fx(Callable<T> c) throws MusicException {
        if (Platform.isFxApplicationThread()) {
            try {
                return c.call();
            } catch (Exception e) {
                throw new MusicException(MusicErrorReason.UNKNOWN, e.getMessage());
            }
        }
        FutureTask<T> task = new FutureTask<>(c);
        Platform.runLater(task);
        try {
            return task.get(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new MusicException(MusicErrorReason.UNKNOWN, "local playback failed");
        }
    }

    private void load(int i, long positionMs, boolean play) throws MusicException {
        if (playlist.isEmpty()) {
            throw new MusicException(MusicErrorReason.NO_CONTEXT, "no audio files loaded");
        }
        index = Math.floorMod(i, playlist.size());
        Path file = playlist.get(index);
        fx(() -> {
            stopPlayer();
            Media media = new Media(file.toUri().toString());
            MediaPlayer mp = new MediaPlayer(media);
            mp.setVolume(volume / 100.0);
            mp.setOnEndOfMedia(() -> {
                try {
                    synchronized (LocalAudioProvider.this) {
                        load(index + 1, 0, true);
                    }
                } catch (MusicException ignored) {
                    // end of list problems are non-fatal
                }
            });
            mp.setOnError(() -> { });
            if (positionMs > 0) {
                mp.setOnReady(() -> mp.seek(Duration.millis(positionMs)));
            }
            player = mp;
            if (play) {
                mp.play();
            }
            return null;
        });
    }

    private void stopPlayer() {
        MediaPlayer p = player;
        player = null;
        if (p != null) {
            Runnable r = () -> {
                p.stop();
                p.dispose();
            };
            if (Platform.isFxApplicationThread()) {
                r.run();
            } else {
                Platform.runLater(r);
            }
        }
    }

    @Override
    public synchronized Optional<PlaybackState> playbackState() throws MusicException {
        if (player == null || index < 0) {
            return Optional.empty();
        }
        MediaPlayer p = player;
        Path file = playlist.get(index);
        boolean playing = p.getStatus() == MediaPlayer.Status.PLAYING;
        long pos = (long) p.getCurrentTime().toMillis();
        long dur = p.getTotalDuration() == null || p.getTotalDuration().isUnknown() ? 0 : (long) p.getTotalDuration().toMillis();
        String title = metadata(p, "title");
        String artist = metadata(p, "artist");
        TrackInfo t = new TrackInfo(file.toUri().toString(), title != null ? title : stripExt(file), artist,
                metadata(p, "album"), null, dur, null);
        return Optional.of(new PlaybackState(playing, t, Math.max(0, pos), null, null, shuffle, volume));
    }

    private static String metadata(MediaPlayer p, String key) {
        Object o = p.getMedia().getMetadata().get(key);
        return o == null ? null : o.toString();
    }

    private static String stripExt(Path p) {
        String n = p.getFileName().toString();
        int i = n.lastIndexOf('.');
        return i < 0 ? n : n.substring(0, i);
    }

    @Override
    public synchronized void resume(String deviceId) throws MusicException {
        if (player == null) {
            Optional<SavedPlayback> saved = memory.recall(id());
            int start = 0;
            long pos = 0;
            if (saved.isPresent() && saved.get().trackUri() != null) {
                for (int i = 0; i < playlist.size(); i++) {
                    if (playlist.get(i).toUri().toString().equals(saved.get().trackUri())) {
                        start = i;
                        pos = saved.get().positionMs() == null ? 0 : saved.get().positionMs();
                        break;
                    }
                }
            }
            load(start, pos, true);
            return;
        }
        MediaPlayer p = player;
        fx(() -> {
            p.play();
            return null;
        });
    }

    @Override
    public synchronized void pause() throws MusicException {
        MediaPlayer p = player;
        if (p == null) {
            return;
        }
        fx(() -> {
            p.pause();
            return null;
        });
        remember();
    }

    private void remember() {
        try {
            playbackState().ifPresent(s -> memory.remember(SavedPlayback.of(id(), s, Instant.now())));
        } catch (MusicException ignored) {
            // best effort
        }
    }

    @Override
    public synchronized void next() throws MusicException {
        load(index + 1, 0, true);
    }

    @Override
    public synchronized void previous() throws MusicException {
        if (player != null && player.getCurrentTime().toSeconds() > 3) {
            seek(0);
            return;
        }
        load(index - 1, 0, true);
    }

    @Override
    public synchronized void seek(long positionMs) throws MusicException {
        MediaPlayer p = player;
        if (p != null) {
            fx(() -> {
                p.seek(Duration.millis(Math.max(0, positionMs)));
                return null;
            });
        }
    }

    @Override
    public synchronized void setVolume(int percent) throws MusicException {
        volume = Math.max(0, Math.min(100, percent));
        MediaPlayer p = player;
        if (p != null) {
            fx(() -> {
                p.setVolume(volume / 100.0);
                return null;
            });
        }
    }

    @Override
    public synchronized void close() {
        remember();
        stopPlayer();
    }

    static boolean isLocalFileUri(String uri) {
        try {
            return uri != null && "file".equals(URI.create(uri).getScheme());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
