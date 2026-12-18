package app.flowcue.app.service;

import app.flowcue.app.AppContext;
import app.flowcue.core.model.BreakMusicBehavior;
import app.flowcue.core.model.EndMusicBehavior;
import app.flowcue.core.model.FocusProfile;
import app.flowcue.core.model.PlaybackPreference;
import app.flowcue.core.settings.AppSettings;
import app.flowcue.music.ConnectionStatus;
import app.flowcue.music.Device;
import app.flowcue.music.MusicCapability;
import app.flowcue.music.MusicCoordinator;
import app.flowcue.music.MusicErrorReason;
import app.flowcue.music.MusicException;
import app.flowcue.music.MusicProvider;
import app.flowcue.music.NoMusicProvider;
import app.flowcue.music.PlaybackMemory;
import app.flowcue.music.PlaybackState;
import app.flowcue.music.PlaylistInfo;
import app.flowcue.music.SavedPlayback;
import app.flowcue.music.spotify.SpotifyConfig;
import app.flowcue.music.spotify.SpotifyProvider;
import app.flowcue.persistence.ConnectionRepository;
import app.flowcue.persistence.PlaybackContextRepository;
import app.flowcue.platform.media.MediaKeysProvider;
import app.flowcue.platform.media.WindowsMediaSessionProvider;
import javafx.application.Platform;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

import java.awt.Desktop;
import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Owns the music providers and the {@link MusicCoordinator}. All provider calls run on the
 * dedicated music thread; results are published to JavaFX properties.
 */
public final class MusicService {
    private static final Logger LOG = Logger.getLogger(MusicService.class.getName());

    public static final Map<String, String> PROVIDERS = new LinkedHashMap<>();

    static {
        PROVIDERS.put("none", "No music (focus only)");
        PROVIDERS.put("spotify", "Spotify (official Web API)");
        PROVIDERS.put("system", "Windows media session (any player)");
        PROVIDERS.put("mediakeys", "Media keys (basic)");
        PROVIDERS.put("local", "Local audio files");
    }

    private final AppContext ctx;
    private final PlaybackMemory memory;
    private final MusicCoordinator coordinator;
    private final LocalAudioProvider local;
    private final MediaKeysProvider mediaKeys;
    private volatile SpotifyProvider spotify;
    private volatile WindowsMediaSessionProvider system;

    private final ObjectProperty<PlaybackState> nowPlaying = new SimpleObjectProperty<>();
    private final ObjectProperty<ConnectionStatus> status = new SimpleObjectProperty<>(NoMusicProvider.INSTANCE.status());
    private final StringProperty lastMessage = new SimpleStringProperty();
    private final StringProperty providerName = new SimpleStringProperty("No music");
    private ScheduledFuture<?> poller;
    private volatile CompletableFuture<Void> loginCancel;
    private volatile long pollEveryMs = 5000;
    private volatile boolean viewVisible = true;

    public MusicService(AppContext ctx) {
        this.ctx = ctx;
        this.memory = new PlaybackMemory() {
            @Override
            public void remember(SavedPlayback s) {
                ctx.store.playback.save(new PlaybackContextRepository.SavedContext(s.provider(), s.trackUri(), s.trackName(),
                        s.artist(), s.contextUri(), s.positionMs(), s.deviceId(), s.deviceName(), s.wasPlaying(), s.savedAt()));
            }

            @Override
            public Optional<SavedPlayback> recall(String provider) {
                return ctx.store.playback.find(provider).map(c -> new SavedPlayback(c.provider(), c.trackUri(), c.trackName(),
                        c.artist(), c.contextUri(), c.positionMs(), c.deviceId(), c.deviceName(), c.wasPlaying(), c.savedAt()));
            }
        };
        this.local = new LocalAudioProvider(memory);
        this.mediaKeys = new MediaKeysProvider(ctx.platform);
        this.coordinator = new MusicCoordinator(NoMusicProvider.INSTANCE, memory, Clock.systemUTC());
        ctx.musicThread.execute(this::initialise);
    }

    private void initialise() {
        AppSettings s = ctx.settings();
        rebuildSpotify(s);
        if (s.localMusicFolder != null) {
            try {
                local.setFolder(Path.of(s.localMusicFolder), s.localShuffle);
            } catch (Exception e) {
                LOG.log(Level.INFO, "Local music folder unavailable", e);
            }
        }
        selectProviderInternal(s.musicProvider);
        schedulePolling();
    }

    private void rebuildSpotify(AppSettings s) {
        spotify = new SpotifyProvider(SpotifyConfig.of(s.spotifyClientId, s.spotifyRedirectPort), ctx.secrets);
    }

    private MusicProvider providerFor(String id) {
        return switch (id == null ? "none" : id) {
            case "spotify" -> spotify;
            case "system" -> {
                if (system == null) {
                    system = new WindowsMediaSessionProvider(ctx.python().orElse(null), ctx.settings().systemMediaAppId);
                }
                yield system;
            }
            case "mediakeys" -> mediaKeys;
            case "local" -> local;
            default -> NoMusicProvider.INSTANCE;
        };
    }

    // ------------------------------------------------------------------ properties

    public ReadOnlyObjectProperty<PlaybackState> nowPlayingProperty() {
        return nowPlaying;
    }

    public ReadOnlyObjectProperty<ConnectionStatus> statusProperty() {
        return status;
    }

    public StringProperty lastMessageProperty() {
        return lastMessage;
    }

    public StringProperty providerNameProperty() {
        return providerName;
    }

    public MusicProvider activeProvider() {
        return coordinator.provider();
    }

    public SpotifyProvider spotify() {
        return spotify;
    }

    public LocalAudioProvider local() {
        return local;
    }

    // ------------------------------------------------------------------ provider selection

    public void selectProvider(String id) {
        ctx.updateSettings(s -> s.musicProvider = PROVIDERS.containsKey(id) ? id : "none");
        ctx.musicThread.execute(() -> selectProviderInternal(id));
    }

    private void selectProviderInternal(String id) {
        MusicProvider p = providerFor(id);
        coordinator.setProvider(p);
        ConnectionStatus st = safeStatus(p);
        fx(() -> {
            providerName.set(p.displayName());
            status.set(st);
            nowPlaying.set(null);
        });
        refreshNowPlaying();
    }

    private static ConnectionStatus safeStatus(MusicProvider p) {
        try {
            return p.status();
        } catch (RuntimeException e) {
            return new ConnectionStatus(ConnectionStatus.State.ERROR, "Status unavailable");
        }
    }

    /** Re-reads settings that affect providers (client id, port, system app id). */
    public void reconfigure() {
        ctx.musicThread.execute(() -> {
            AppSettings s = ctx.settings();
            boolean spotifyActive = coordinator.provider() == spotify;
            rebuildSpotify(s);
            if (system != null) {
                system.setPreferredAppId(s.systemMediaAppId);
            }
            if (spotifyActive || "spotify".equals(s.musicProvider)) {
                selectProviderInternal(s.musicProvider);
            }
        });
    }

    // ------------------------------------------------------------------ Spotify connection

    public CompletableFuture<String> connectSpotify() {
        CompletableFuture<String> result = new CompletableFuture<>();
        CompletableFuture<Void> cancel = new CompletableFuture<>();
        loginCancel = cancel;
        Thread t = new Thread(() -> {
            try {
                String name = spotify.connect(MusicService::openBrowser, cancel);
                ctx.store.connections.save(new ConnectionRepository.Connection("spotify", name, Instant.now(),
                        spotify.grantedScopes()));
                ctx.updateSettings(s -> s.musicProvider = "spotify");
                ctx.musicThread.execute(() -> selectProviderInternal("spotify"));
                result.complete(name);
            } catch (MusicException e) {
                result.completeExceptionally(e);
            } catch (RuntimeException e) {
                LOG.log(Level.WARNING, "Spotify connection failed", e);
                result.completeExceptionally(new MusicException(MusicErrorReason.UNKNOWN));
            }
        }, "flowcue-spotify-login");
        t.setDaemon(true);
        t.start();
        return result;
    }

    public void cancelSpotifyLogin() {
        CompletableFuture<Void> c = loginCancel;
        if (c != null) {
            c.complete(null);
        }
    }

    public void disconnectSpotify() {
        ctx.musicThread.execute(() -> {
            spotify.disconnect();
            ctx.store.connections.delete("spotify");
            ctx.store.playback.delete("spotify");
            if (coordinator.provider() == spotify) {
                fx(() -> {
                    status.set(spotify.status());
                    nowPlaying.set(null);
                });
            }
        });
    }

    static void openBrowser(URI uri) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(uri);
                return;
            }
        } catch (Exception e) {
            LOG.log(Level.INFO, "Desktop browse failed", e);
        }
        String os = System.getProperty("os.name", "").toLowerCase();
        try {
            if (os.startsWith("windows")) {
                new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", uri.toString()).start();
            } else if (os.contains("mac")) {
                new ProcessBuilder("open", uri.toString()).start();
            } else {
                new ProcessBuilder("xdg-open", uri.toString()).start();
            }
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Could not open browser", e);
        }
    }

    /** Opens the current track (or Spotify itself) in the Spotify app/web player. */
    public void openInSpotify() {
        PlaybackState s = nowPlaying.get();
        String url = s != null && s.track() != null && s.track().externalUrl() != null
                ? s.track().externalUrl() : "https://open.spotify.com/";
        openBrowser(URI.create(url));
    }

    // ------------------------------------------------------------------ session hooks

    public MusicCoordinator.Preferences preferences(FocusProfile profile) {
        AppSettings s = ctx.settings();
        PlaybackPreference pref = profile != null && profile.playback() != null ? profile.playback() : s.playback;
        String playlist = profile != null && profile.playlistUri() != null ? profile.playlistUri() : null;
        return new MusicCoordinator.Preferences(pref, playlist, s.fallbackPlaylistUri, s.breakPlaylistUri,
                s.preferredDeviceId, s.breakVolumePercent);
    }

    public void onFocusStart(FocusProfile profile) {
        MusicCoordinator.Preferences prefs = preferences(profile);
        ctx.musicThread.execute(() -> report(coordinator.onFocusStart(prefs)));
    }

    public void onBreakStart(BreakMusicBehavior behavior, FocusProfile profile) {
        MusicCoordinator.Preferences prefs = preferences(profile);
        ctx.musicThread.execute(() -> report(coordinator.onBreakStart(behavior, prefs)));
    }

    public void onFocusResume(FocusProfile profile) {
        MusicCoordinator.Preferences prefs = preferences(profile);
        ctx.musicThread.execute(() -> report(coordinator.onFocusResume(prefs)));
    }

    public void onSessionEnd(EndMusicBehavior behavior) {
        ctx.musicThread.execute(() -> report(coordinator.onSessionEnd(behavior)));
    }

    private void report(MusicCoordinator.Outcome o) {
        fx(() -> lastMessage.set(o.message()));
        if (o.failed()) {
            String action = o.reason() == MusicErrorReason.NO_DEVICE && coordinator.provider() == spotify
                    ? "Open Spotify" : null;
            ctx.notifier.banner(o.message() + " Your focus session continues.", Notifier.Level.WARN, action,
                    action == null ? null : this::openInSpotify);
        }
        refreshNowPlaying();
    }

    // ------------------------------------------------------------------ manual controls

    public void togglePlayPause() {
        run(MusicProvider::togglePlayPause);
    }

    public void next() {
        run(MusicProvider::next);
    }

    public void previous() {
        run(MusicProvider::previous);
    }

    public void setVolume(int pct) {
        run(p -> p.setVolume(pct));
    }

    public void seek(long ms) {
        run(p -> p.seek(ms));
    }

    public void playPlaylist(String uri, boolean shuffle) {
        run(p -> p.playContext(uri, null, null, shuffle, ctx.settings().preferredDeviceId));
    }

    /** Resume after an interruption reminder. */
    public void resumeNow() {
        run(p -> p.resume(ctx.settings().preferredDeviceId));
    }

    public CompletableFuture<List<Device>> devices() {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return coordinator.provider().supports(MusicCapability.DEVICE_SELECTION)
                        ? coordinator.provider().devices() : List.<Device>of();
            } catch (MusicException e) {
                throw new RuntimeException(e.getMessage());
            }
        }, ctx.musicThread);
    }

    public CompletableFuture<List<PlaylistInfo>> playlists() {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return coordinator.provider().supports(MusicCapability.PLAYLISTS)
                        ? coordinator.provider().playlists() : List.<PlaylistInfo>of();
            } catch (MusicException e) {
                throw new RuntimeException(e.getMessage());
            }
        }, ctx.musicThread);
    }

    public CompletableFuture<List<WindowsMediaSessionProvider.Session>> systemSessions() {
        return CompletableFuture.supplyAsync(() -> {
            try {
                MusicProvider p = providerFor("system");
                return ((WindowsMediaSessionProvider) p).sessions();
            } catch (MusicException e) {
                throw new RuntimeException(e.getMessage());
            }
        }, ctx.musicThread);
    }

    public CompletableFuture<Integer> setLocalFolder(Path dir, boolean shuffle) {
        ctx.updateSettings(s -> {
            s.localMusicFolder = dir == null ? null : dir.toString();
            s.localShuffle = shuffle;
        });
        return CompletableFuture.supplyAsync(() -> {
            try {
                int n = local.setFolder(dir, shuffle);
                if (coordinator.provider() == local) {
                    fx(() -> status.set(local.status()));
                }
                return n;
            } catch (Exception e) {
                throw new RuntimeException("Could not read that folder");
            }
        }, ctx.musicThread);
    }

    private interface Op {
        void apply(MusicProvider p) throws MusicException;
    }

    private void run(Op op) {
        ctx.musicThread.execute(() -> {
            try {
                op.apply(coordinator.provider());
                fx(() -> lastMessage.set(null));
            } catch (MusicException e) {
                fx(() -> lastMessage.set(e.reason().userMessage()));
            }
            try {
                Thread.sleep(250); // let the service apply the command before re-reading state
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            refreshNowPlaying();
        });
    }

    // ------------------------------------------------------------------ polling

    /** The UI tells us whether a player is visible; polling slows down when nothing shows it. */
    public void setPlayerVisible(boolean visible) {
        viewVisible = visible;
        schedulePolling();
    }

    private synchronized void schedulePolling() {
        long every = viewVisible ? (coordinator.provider().id().equals("system") ? 10_000 : 5_000) : 30_000;
        if (poller != null && every == pollEveryMs && !poller.isDone()) {
            return;
        }
        if (poller != null) {
            poller.cancel(false);
        }
        pollEveryMs = every;
        poller = ctx.scheduler.scheduleWithFixedDelay(() -> ctx.musicThread.execute(this::poll), every, every,
                TimeUnit.MILLISECONDS);
    }

    private void poll() {
        boolean focusing = ctx.session != null && ctx.session.isFocusing();
        if (focusing && ctx.settings().interruptionReminders && coordinator.detectInterruption()) {
            ctx.notifier.banner("Your music stopped.", Notifier.Level.INFO, "Resume music", this::resumeNow);
        }
        if (viewVisible || focusing) {
            refreshNowPlaying();
        }
    }

    public void refreshNowPlaying() {
        ctx.musicThread.execute(() -> {
            MusicProvider p = coordinator.provider();
            ConnectionStatus st = safeStatus(p);
            PlaybackState state = null;
            if (p.supports(MusicCapability.PLAYBACK_STATE) && st.isConnected()) {
                try {
                    state = p.playbackState().orElse(null);
                } catch (MusicException e) {
                    st = e.reason() == MusicErrorReason.RATE_LIMITED ? st
                            : new ConnectionStatus(ConnectionStatus.State.ERROR, e.reason().userMessage());
                }
            }
            PlaybackState fs = state;
            ConnectionStatus fst = st;
            fx(() -> {
                nowPlaying.set(fs);
                status.set(fst);
            });
        });
    }

    public void shutdown() {
        if (poller != null) {
            poller.cancel(false);
        }
        try {
            local.close();
        } catch (RuntimeException ignored) {
            // shutting down
        }
    }

    private static void fx(Runnable r) {
        if (Platform.isFxApplicationThread()) {
            r.run();
        } else {
            try {
                Platform.runLater(r);
            } catch (IllegalStateException ignored) {
                // toolkit not running (tests / shutdown)
            }
        }
    }

    public void forEachProvider(Consumer<MusicProvider> c) {
        c.accept(spotify);
        c.accept(local);
        c.accept(mediaKeys);
    }
}
