package app.flowcue.app.ui.views;

import app.flowcue.app.AppContext;
import app.flowcue.app.service.MusicService;
import app.flowcue.app.ui.PlayerPane;
import app.flowcue.app.ui.Ui;
import app.flowcue.app.ui.View;
import app.flowcue.core.model.BreakMusicBehavior;
import app.flowcue.core.model.EndMusicBehavior;
import app.flowcue.core.model.PlaybackPreference;
import app.flowcue.core.settings.AppSettings;
import app.flowcue.music.Device;
import app.flowcue.music.MetadataSanitizer;
import app.flowcue.music.MusicException;
import app.flowcue.music.PlaylistInfo;
import app.flowcue.platform.media.WindowsMediaSessionProvider;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;

import java.io.File;
import java.nio.file.Path;
import java.util.Map;

/** Music connections, player and music behaviour. */
public final class MusicView implements View {
    private final AppContext ctx;
    private final VBox root = new VBox(20);
    private final ToggleGroup providerGroup = new ToggleGroup();
    private final Label spotifyStatus = Ui.label("", "muted");
    private final TextField clientId = new TextField();
    private final TextField port = new TextField();
    private final Button connect = new Button("Connect Spotify");
    private final Button cancel = new Button("Cancel sign-in");
    private final Button disconnect = new Button("Disconnect");
    private final ComboBox<Device> devices = new ComboBox<>();
    private final ComboBox<PlaylistInfo> playlists = new ComboBox<>();
    private final ComboBox<WindowsMediaSessionProvider.Session> sessions = new ComboBox<>();
    private final Label systemStatus = Ui.label("", "muted");
    private final Label localStatus = Ui.label("", "muted");

    public MusicView(AppContext ctx) {
        this.ctx = ctx;
        build();
    }

    @Override
    public String title() {
        return "Music";
    }

    @Override
    public Node node() {
        return Ui.page(root);
    }

    @Override
    public void onShow() {
        refreshSpotifyStatus();
        ctx.music.refreshNowPlaying();
    }

    private void build() {
        root.getChildren().add(Ui.label("Music", "h1"));
        root.getChildren().add(Ui.label("Music is FlowCue's cue to focus. Pick where it comes from; focus works without it too.", "muted"));
        root.getChildren().add(new PlayerPane(ctx, false));
        root.getChildren().add(providerCard());
        root.getChildren().add(spotifyCard());
        root.getChildren().add(systemCard());
        root.getChildren().add(localCard());
        root.getChildren().add(behaviourCard());
    }

    private Node providerCard() {
        VBox list = new VBox(8);
        String current = ctx.settings().musicProvider;
        for (Map.Entry<String, String> e : MusicService.PROVIDERS.entrySet()) {
            RadioButton rb = new RadioButton(e.getValue());
            rb.setToggleGroup(providerGroup);
            rb.setUserData(e.getKey());
            rb.setSelected(e.getKey().equals(current));
            rb.setOnAction(x -> ctx.music.selectProvider(e.getKey()));
            list.getChildren().add(rb);
        }
        return Ui.card(Ui.label("Music source", "h3"), list, Ui.label(
                "Spotify gives the best experience (resume, last track, playlists) but needs a free Spotify developer app "
                        + "and Spotify Premium for playback control. The Windows media session works with the Spotify desktop "
                        + "app and most players without any account, but it has no listening history.", "caption"));
    }

    private Node spotifyCard() {
        AppSettings s = ctx.settings();
        clientId.setText(s.spotifyClientId == null ? "" : s.spotifyClientId);
        clientId.setPromptText("Spotify Client ID (32 characters)");
        clientId.setAccessibleText("Spotify Client ID");
        port.setText(String.valueOf(s.spotifyRedirectPort));
        port.setPrefColumnCount(6);
        port.setAccessibleText("Redirect port");
        Label redirect = Ui.label("", "caption");
        redirect.textProperty().bind(port.textProperty().map(p -> "Redirect URI to register: http://127.0.0.1:" + p + "/callback"));

        Button save = Ui.button("Save", this::saveSpotifyConfig, "ghost");
        connect.getStyleClass().add("primary");
        connect.setOnAction(e -> connectSpotify());
        cancel.setOnAction(e -> ctx.music.cancelSpotifyLogin());
        cancel.setVisible(false);
        cancel.managedProperty().bind(cancel.visibleProperty());
        clientId.setPrefColumnCount(30);
        disconnect.getStyleClass().add("ghost");
        disconnect.setOnAction(e -> {
            if (Ui.confirm(root.getScene().getWindow(), "Disconnect Spotify?",
                    "FlowCue will delete its stored Spotify sign-in from this computer. To fully revoke access, also remove "
                            + "FlowCue under Apps in your Spotify account settings.", "Disconnect")) {
                ctx.music.disconnectSpotify();
                spotifyStatus.setText("Disconnected.");
            }
        });

        devices.setPromptText("Preferred device (optional)");
        devices.setOnAction(e -> {
            Device d = devices.getValue();
            if (d != null) {
                ctx.updateSettings(x -> x.preferredDeviceId = d.id());
            }
        });
        Button loadDevices = Ui.button("Find devices", () -> Ui.then(ctx.music.devices(), list -> {
            devices.getItems().setAll(list);
            if (list.isEmpty()) {
                spotifyStatus.setText("No devices found. Open Spotify on your computer or phone first.");
            }
        }, err -> spotifyStatus.setText(err)), "ghost");

        playlists.setPromptText("Choose a playlist");
        playlists.setMaxWidth(320);
        Button loadPlaylists = Ui.button("Load my playlists", () -> Ui.then(ctx.music.playlists(),
                playlists.getItems()::setAll, err -> spotifyStatus.setText(err)), "ghost");
        Button asFallback = Ui.button("Use as fallback", () -> {
            PlaylistInfo p = playlists.getValue();
            if (p != null) {
                ctx.updateSettings(x -> x.fallbackPlaylistUri = p.uri());
                spotifyStatus.setText("\"" + p.name() + "\" will play when there's nothing to resume.");
            }
        }, "ghost", "chip");
        Button asBreak = Ui.button("Use for breaks", () -> {
            PlaylistInfo p = playlists.getValue();
            if (p != null) {
                ctx.updateSettings(x -> x.breakPlaylistUri = p.uri());
                spotifyStatus.setText("\"" + p.name() + "\" set as your break playlist.");
            }
        }, "ghost", "chip");
        Button playNow = Ui.button("Play", () -> {
            PlaylistInfo p = playlists.getValue();
            if (p != null) {
                ctx.music.playPlaylist(p.uri(), false);
            }
        }, "ghost", "chip");

        Label steps = Ui.label("""
                Set up once:
                1. Sign in at developer.spotify.com/dashboard and create an app (any name).
                2. Add the redirect URI shown below, select "Web API", and save.
                3. While the app is in Development Mode, add your Spotify account under User Management.
                4. Copy the app's Client ID here, then Connect. FlowCue never asks for a client secret or your password.""",
                "caption");

        return Ui.card(Ui.label("Spotify", "h3"), steps,
                Ui.row(8, clientId, Ui.label("Port", "caption"), port, save), redirect,
                Ui.row(8, connect, cancel, disconnect), spotifyStatus,
                Ui.row(8, loadDevices, devices), Ui.row(8, loadPlaylists, playlists, playNow, asFallback, asBreak),
                Ui.label("FlowCue uses the official Spotify Web API. Spotify is a trademark of Spotify AB; FlowCue is not "
                        + "affiliated with or endorsed by Spotify.", "caption"));
    }

    private void saveSpotifyConfig() {
        String id = clientId.getText().strip();
        int p;
        try {
            p = Integer.parseInt(port.getText().strip());
        } catch (NumberFormatException e) {
            spotifyStatus.setText("The port must be a number between 1024 and 65535.");
            return;
        }
        if (!id.isEmpty() && !id.matches("[0-9a-zA-Z]{16,64}")) {
            spotifyStatus.setText("That doesn't look like a Spotify Client ID (letters and digits only).");
            return;
        }
        if (p < 1024 || p > 65535) {
            spotifyStatus.setText("The port must be between 1024 and 65535.");
            return;
        }
        ctx.updateSettings(s -> {
            s.spotifyClientId = id.isEmpty() ? null : id;
            s.spotifyRedirectPort = p;
        });
        ctx.music.reconfigure();
        spotifyStatus.setText("Saved.");
    }

    private void connectSpotify() {
        saveSpotifyConfig();
        if (ctx.settings().spotifyClientId == null) {
            spotifyStatus.setText("Enter your Client ID first.");
            return;
        }
        // reconfigure runs on the music thread; connect after it
        ctx.musicThread.execute(() -> javafx.application.Platform.runLater(() -> {
            spotifyStatus.setText("Finish signing in in your browser...");
            connect.setDisable(true);
            cancel.setVisible(true);
            Ui.then(ctx.music.connectSpotify(), name -> {
                connect.setDisable(false);
                cancel.setVisible(false);
                spotifyStatus.setText("Connected" + (name == null ? "" : " as " + name) + ".");
                selectProviderRadio("spotify");
            }, err -> {
                connect.setDisable(false);
                cancel.setVisible(false);
                spotifyStatus.setText(err);
            });
        }));
    }

    private void refreshSpotifyStatus() {
        Ui.then(ctx.async(() -> ctx.music.spotify().status()), st -> spotifyStatus.setText(st.detail()), e -> { });
    }

    private void selectProviderRadio(String id) {
        providerGroup.getToggles().stream().filter(t -> id.equals(t.getUserData())).findFirst()
                .ifPresent(t -> t.setSelected(true));
    }

    private Node systemCard() {
        boolean windows = ctx.platform.name().equals("Windows");
        sessions.setPromptText("Automatic (prefers Spotify, skips browsers)");
        sessions.setMaxWidth(380);
        Button detect = Ui.button("Detect media apps", () -> {
            systemStatus.setText("Looking for media sessions...");
            Ui.then(ctx.music.systemSessions(), list -> {
                sessions.getItems().setAll(list);
                systemStatus.setText(list.isEmpty() ? "No media sessions found. Start playing something first."
                        : list.size() + " media session(s) found.");
            }, systemStatus::setText);
        }, "ghost");
        Button use = Ui.button("Use selected app", () -> {
            var s = sessions.getValue();
            ctx.updateSettings(x -> x.systemMediaAppId = s == null ? null : s.appId());
            ctx.music.reconfigure();
            systemStatus.setText(s == null ? "Automatic selection." : "FlowCue will control " + s + ".");
        }, "ghost");
        Button auto = Ui.button("Automatic", () -> {
            sessions.setValue(null);
            ctx.updateSettings(x -> x.systemMediaAppId = null);
            ctx.music.reconfigure();
            systemStatus.setText("Automatic selection.");
        }, "ghost", "chip");
        String availability = !windows ? "Available on Windows only. Linux MPRIS and macOS support are planned."
                : ctx.python().isPresent() ? "Python found: " + ctx.python().get().describe()
                : "Needs Python 3.12+ (python.org) and: py -m pip install winrt-Windows.Media.Control winrt-Windows.Foundation";
        VBox card = Ui.card(Ui.label("Windows media session", "h3"),
                Ui.label("Reads what Windows shows in its media overlay and sends play/pause/skip. Works with the Spotify "
                        + "desktop app and most players. Distinct from the official Spotify integration.", "caption"),
                Ui.label(availability, "caption"), Ui.row(8, detect, sessions, use, auto), systemStatus);
        card.setDisable(!windows);
        return card;
    }

    private Node localCard() {
        AppSettings s = ctx.settings();
        CheckBox shuffle = new CheckBox("Shuffle");
        shuffle.setSelected(s.localShuffle);
        localStatus.setText(s.localMusicFolder == null ? "No folder chosen." : s.localMusicFolder);
        Button choose = Ui.button("Choose folder...", () -> {
            DirectoryChooser dc = new DirectoryChooser();
            dc.setTitle("Choose a folder with music");
            File f = dc.showDialog(root.getScene().getWindow());
            if (f != null) {
                loadFolder(f.toPath(), shuffle.isSelected());
            }
        }, "ghost");
        shuffle.setOnAction(e -> {
            String folder = ctx.settings().localMusicFolder;
            if (folder != null) {
                loadFolder(Path.of(folder), shuffle.isSelected());
            }
        });
        return Ui.card(Ui.label("Local audio files", "h3"),
                Ui.label("Plays MP3, M4A/AAC, WAV and AIFF files from a folder on this computer (up to 3 levels deep).", "caption"),
                Ui.row(8, choose, shuffle), localStatus);
    }

    private void loadFolder(Path dir, boolean shuffle) {
        localStatus.setText("Scanning...");
        Ui.then(ctx.music.setLocalFolder(dir, shuffle),
                n -> localStatus.setText(n + " track(s) in " + dir + (n == 0 ? ". No supported files found." : "")),
                localStatus::setText);
    }

    private Node behaviourCard() {
        AppSettings s = ctx.settings();
        GridPane g = new GridPane();
        g.setHgap(14);
        g.setVgap(10);

        ComboBox<PlaybackPreference> start = new ComboBox<>();
        start.getItems().setAll(PlaybackPreference.values());
        start.setValue(s.playback);
        start.setOnAction(e -> ctx.updateSettings(x -> x.playback = start.getValue()));

        ComboBox<BreakMusicBehavior> brk = new ComboBox<>();
        brk.getItems().setAll(BreakMusicBehavior.values());
        brk.setValue(s.breakMusic);
        brk.setOnAction(e -> ctx.updateSettings(x -> x.breakMusic = brk.getValue()));

        ComboBox<EndMusicBehavior> end = new ComboBox<>();
        end.getItems().setAll(EndMusicBehavior.values());
        end.setValue(s.endMusic);
        end.setOnAction(e -> ctx.updateSettings(x -> x.endMusic = end.getValue()));

        Slider vol = new Slider(0, 100, s.breakVolumePercent);
        vol.setShowTickLabels(true);
        vol.setMajorTickUnit(25);
        vol.valueChangingProperty().addListener((o, a, ch) -> {
            if (!ch) {
                ctx.updateSettings(x -> x.breakVolumePercent = (int) vol.getValue());
            }
        });

        TextField fallback = uriField(s.fallbackPlaylistUri, uri -> ctx.updateSettings(x -> x.fallbackPlaylistUri = uri));
        TextField breakList = uriField(s.breakPlaylistUri, uri -> ctx.updateSettings(x -> x.breakPlaylistUri = uri));

        CheckBox reminders = new CheckBox("Remind me once if music stops during focus");
        reminders.setSelected(s.interruptionReminders);
        reminders.setOnAction(e -> ctx.updateSettings(x -> x.interruptionReminders = reminders.isSelected()));

        int r = 0;
        g.addRow(r++, Ui.label("When I Lock In"), start);
        g.addRow(r++, Ui.label("During breaks"), brk);
        g.addRow(r++, Ui.label("Break volume (%)"), vol);
        g.addRow(r++, Ui.label("When the session ends"), end);
        g.addRow(r++, Ui.label("Fallback playlist"), fallback);
        g.addRow(r, Ui.label("Break playlist"), breakList);
        return Ui.card(Ui.label("Music behaviour", "h3"), g, reminders,
                Ui.label("Profiles can override these. Exact positions are restored only when the service reports them; "
                        + "Spotify's history doesn't include positions, so the most recent track starts from the beginning.",
                        "caption"));
    }

    private TextField uriField(String value, java.util.function.Consumer<String> save) {
        TextField f = new TextField(value == null ? "" : value);
        f.setPromptText("Spotify playlist link or URI");
        f.setPrefColumnCount(28);
        f.focusedProperty().addListener((o, was, now) -> {
            if (!now) {
                String text = f.getText().strip();
                String uri = text.isEmpty() ? null : MetadataSanitizer.normalizeSpotifyUri(text);
                if (!text.isEmpty() && uri == null) {
                    f.setStyle("-fx-border-color: -fc-error;");
                    return;
                }
                f.setStyle(null);
                if (uri != null) {
                    f.setText(uri);
                }
                save.accept(uri);
            }
        });
        return f;
    }

    static String reason(Throwable t) {
        return t instanceof MusicException me ? me.reason().userMessage() : t.getMessage();
    }
}
