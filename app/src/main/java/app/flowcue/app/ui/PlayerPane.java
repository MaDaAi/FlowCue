package app.flowcue.app.ui;

import app.flowcue.app.AppContext;
import app.flowcue.core.util.Durations;
import app.flowcue.music.ConnectionStatus;
import app.flowcue.music.MusicCapability;
import app.flowcue.music.MusicProvider;
import app.flowcue.music.PlaybackState;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.Slider;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;

import java.time.Duration;

/** Now-playing card with controls. Only shows controls the active provider supports. */
public final class PlayerPane extends VBox {
    private final AppContext ctx;
    private final ImageView art = new ImageView();
    private final Label artPlaceholder = Ui.label("\u266B", "h1", "muted");
    private final Label title = Ui.label("Nothing playing", "track-title");
    private final Label artist = Ui.label("", "muted");
    private final Label device = Ui.label("", "caption");
    private final Label provider = Ui.label("", "caption");
    private final Label message = Ui.label("", "caption");
    private final ProgressBar progress = new ProgressBar(0);
    private final Label time = Ui.label("", "caption");
    private final Button prev;
    private final Button play;
    private final Button next;
    private final Slider volume = new Slider(0, 100, 50);
    private final Button openSpotify;
    private String lastArtUrl;
    private boolean draggingVolume;

    public PlayerPane(AppContext ctx, boolean compact) {
        this.ctx = ctx;
        getStyleClass().add("card");
        setSpacing(10);

        art.setFitWidth(compact ? 56 : 84);
        art.setFitHeight(compact ? 56 : 84);
        art.setPreserveRatio(true);
        Rectangle clip = new Rectangle(art.getFitWidth(), art.getFitHeight());
        clip.setArcWidth(16);
        clip.setArcHeight(16);
        art.setClip(clip);
        StackPane artBox = new StackPane(artPlaceholder, art);
        artBox.getStyleClass().add("artwork");
        artBox.setMinSize(art.getFitWidth(), art.getFitHeight());
        artBox.setMaxSize(art.getFitWidth(), art.getFitHeight());
        artBox.setAccessibleText("Album artwork");

        prev = Ui.iconButton("\u23EE", "Previous track", ctx.music::previous);
        play = Ui.iconButton("\u23EF", "Play or pause", ctx.music::togglePlayPause);
        next = Ui.iconButton("\u23ED", "Next track", ctx.music::next);
        openSpotify = Ui.button("Open in Spotify", ctx.music::openInSpotify, "ghost", "chip");

        volume.setPrefWidth(110);
        volume.setAccessibleText("Volume");
        volume.valueChangingProperty().addListener((o, a, changing) -> {
            draggingVolume = changing;
            if (!changing) {
                ctx.music.setVolume((int) volume.getValue());
            }
        });

        VBox meta = new VBox(2, title, artist, device);
        HBox.setHgrow(meta, Priority.ALWAYS);
        HBox top = new HBox(14, artBox, meta);
        top.setAlignment(Pos.CENTER_LEFT);

        progress.setMaxWidth(Double.MAX_VALUE);
        progress.setPrefHeight(6);
        progress.setAccessibleText("Playback progress");
        HBox.setHgrow(progress, Priority.ALWAYS);
        HBox progressRow = Ui.row(10, progress, time);

        HBox controls = Ui.row(6, prev, play, next, Ui.spacer(), Ui.label("Vol", "caption"), volume);
        HBox footer = Ui.row(8, provider, Ui.spacer(), openSpotify);

        getChildren().addAll(Ui.label("Music", "h3"), top, progressRow, controls, footer, message);
        message.textProperty().bind(ctx.music.lastMessageProperty());
        message.visibleProperty().bind(message.textProperty().isNotEmpty());
        message.managedProperty().bind(message.visibleProperty());

        ctx.music.nowPlayingProperty().addListener((o, a, s) -> render());
        ctx.music.statusProperty().addListener((o, a, s) -> render());
        render();
    }

    private void render() {
        PlaybackState s = ctx.music.nowPlayingProperty().get();
        ConnectionStatus st = ctx.music.statusProperty().get();
        MusicProvider p = ctx.music.activeProvider();
        provider.setText(p.displayName() + (st == null ? "" : " \u00B7 " + st.detail()));
        boolean spotify = "spotify".equals(p.id());
        openSpotify.setVisible(spotify);
        openSpotify.setManaged(spotify);
        prev.setDisable(!p.supports(MusicCapability.PREVIOUS));
        next.setDisable(!p.supports(MusicCapability.NEXT));
        play.setDisable("none".equals(p.id()));
        boolean vol = p.supports(MusicCapability.VOLUME) && s != null && s.volumePercent() != null;
        volume.setDisable(!vol);
        if (vol && !draggingVolume) {
            volume.setValue(s.volumePercent());
        }
        if (s == null || s.track() == null) {
            title.setText("none".equals(p.id()) ? "Music isn't managed" : "Nothing playing");
            artist.setText("none".equals(p.id()) ? "Choose a music source on the Music screen"
                    : p.supports(MusicCapability.PLAYBACK_STATE) ? "" : "This source can't report what's playing");
            device.setText("");
            progress.setProgress(0);
            time.setText("");
            setArt(null);
            play.setText("\u23EF");
            return;
        }
        title.setText(s.track().name() == null ? "Unknown track" : s.track().name());
        artist.setText(s.track().artists() == null ? "" : s.track().artists());
        device.setText((s.playing() ? "Playing" : "Paused") + (s.device() == null ? "" : " on " + s.device().name()));
        play.setText(s.playing() ? "\u23F8" : "\u25B6");
        play.setAccessibleText(s.playing() ? "Pause" : "Play");
        long dur = s.track().durationMs();
        progress.setProgress(dur > 0 ? Math.min(1, (double) s.progressMs() / dur) : 0);
        time.setText(dur > 0 ? Durations.clock(Duration.ofMillis(s.progressMs())) + " / " + Durations.clock(Duration.ofMillis(dur)) : "");
        setArt(s.track().artworkUrl());
    }

    private void setArt(String url) {
        if (url == null) {
            art.setImage(null);
            artPlaceholder.setVisible(true);
            lastArtUrl = null;
            return;
        }
        if (url.equals(lastArtUrl)) {
            return;
        }
        lastArtUrl = url;
        // background loading; only https URLs reach here (sanitized by the provider)
        Image img = new Image(url, 168, 168, true, true, true);
        art.setImage(img);
        artPlaceholder.setVisible(false);
    }
}
