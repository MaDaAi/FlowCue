package app.flowcue.app.desktop;

import app.flowcue.app.AppContext;
import app.flowcue.app.ui.Theme;
import app.flowcue.app.ui.Ui;
import app.flowcue.core.focus.FocusSnapshot;
import app.flowcue.core.focus.FocusState;
import app.flowcue.core.util.Durations;
import app.flowcue.music.PlaybackState;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;

/**
 * Compact always-on-top mini player. Drag anywhere to move; position is remembered per
 * monitor layout and reset to the primary screen if that monitor is gone.
 * Click-through is not offered: JavaFX has no supported way to make a window ignore input.
 */
public final class FloatingWidget {
    private final AppContext ctx;
    private Stage stage;
    private final Label state = new Label();
    private final Label timer = Ui.label("00:00", "widget-timer");
    private final Label track = Ui.label("", "caption");
    private final ImageView art = new ImageView();
    private final HBox buttons = new HBox(6);
    private final VBox expandedBox = new VBox(4);
    private double dragX, dragY;
    private FocusState rendered;

    public FloatingWidget(AppContext ctx) {
        this.ctx = ctx;
    }

    public boolean isShowing() {
        return stage != null && stage.isShowing();
    }

    public void toggle(Window owner) {
        if (isShowing()) {
            hide();
        } else {
            show(owner);
        }
    }

    public void show(Window owner) {
        if (stage == null) {
            build(owner);
        }
        applySettings();
        stage.show();
        ctx.updateSettings(s -> s.widgetEnabled = true);
        ctx.music.setPlayerVisible(true);
    }

    public void hide() {
        if (stage != null) {
            savePosition();
            stage.hide();
        }
        ctx.updateSettings(s -> s.widgetEnabled = false);
    }

    private void build(Window owner) {
        stage = new Stage(StageStyle.TRANSPARENT);
        if (owner != null) {
            // owned by a hidden utility window so it has no taskbar button of its own
            stage.initOwner(owner);
        }
        stage.setTitle("FlowCue mini player");
        state.getStyleClass().add("state-pill");
        art.setFitWidth(40);
        art.setFitHeight(40);
        art.setPreserveRatio(true);
        Button expand = Ui.iconButton("\u2195", "Expand or collapse", () -> {
            ctx.updateSettings(s -> s.widgetExpanded = !s.widgetExpanded);
            applySettings();
        });
        Button close = Ui.iconButton("\u2715", "Hide mini player", this::hide);
        expand.getStyleClass().add("chip");
        close.getStyleClass().add("chip");
        HBox top = Ui.row(8, state, timer, Ui.spacer(), expand, close);
        buttons.setAlignment(Pos.CENTER_LEFT);
        expandedBox.getChildren().addAll(Ui.row(8, art, track));
        VBox box = new VBox(6, top, buttons, expandedBox);
        box.getStyleClass().add("widget");
        box.setPrefWidth(320);
        box.setOnMousePressed(e -> {
            dragX = e.getScreenX() - stage.getX();
            dragY = e.getScreenY() - stage.getY();
        });
        box.setOnMouseDragged(e -> {
            stage.setX(e.getScreenX() - dragX);
            stage.setY(e.getScreenY() - dragY);
        });
        box.setOnMouseReleased(e -> savePosition());
        Scene scene = new Scene(box);
        scene.setFill(Color.TRANSPARENT);
        Theme.register(scene, ctx.settings());
        stage.setScene(scene);
        restorePosition();
        ctx.session.snapshotProperty().addListener((o, a, s) -> render(s));
        ctx.music.nowPlayingProperty().addListener((o, a, p) -> renderTrack(p));
        render(ctx.session.snapshotProperty().get());
        renderTrack(ctx.music.nowPlayingProperty().get());
    }

    private void applySettings() {
        var s = ctx.settings();
        stage.setAlwaysOnTop(s.widgetAlwaysOnTop);
        stage.setOpacity(s.widgetOpacity);
        expandedBox.setVisible(s.widgetExpanded);
        expandedBox.setManaged(s.widgetExpanded);
        Theme.register(stage.getScene(), s);
        stage.sizeToScene();
    }

    private void render(FocusSnapshot s) {
        if (s == null || stage == null) {
            return;
        }
        state.getStyleClass().removeAll("off", "focus", "break");
        switch (s.state()) {
            case OFF -> {
                state.setText("\u25CB Off");
                state.getStyleClass().add("off");
                timer.setText("--:--");
            }
            case FOCUS -> {
                state.setText("\u25CF Focus");
                state.getStyleClass().add("focus");
                timer.setText(Durations.clock(s.focusRemaining() != null ? s.focusRemaining() : s.focusElapsed()));
            }
            case BREAK -> {
                state.setText("\u275A\u275A Break");
                state.getStyleClass().add("break");
                timer.setText(Durations.clock(s.breakRemaining() != null ? s.breakRemaining() : s.currentBreakElapsed()));
            }
        }
        if (s.state() != rendered) {
            rendered = s.state();
            buttons.getChildren().clear();
            Button play = Ui.iconButton("\u23EF", "Play or pause", ctx.music::togglePlayPause);
            play.getStyleClass().add("chip");
            buttons.getChildren().add(play);
            switch (s.state()) {
                case OFF -> buttons.getChildren().add(Ui.button(ctx.settings().lockInLabel, ctx.session::lockIn, "primary", "chip"));
                case FOCUS -> buttons.getChildren().addAll(
                        Ui.button("Break", ctx.session::takeDefaultBreak, "break-btn", "chip"),
                        Ui.button("End", ctx.session::endSession, "ghost", "chip"));
                case BREAK -> buttons.getChildren().addAll(
                        Ui.button("Resume Focus", ctx.session::resumeFocus, "primary", "chip"),
                        Ui.button("End", ctx.session::endSession, "ghost", "chip"));
            }
            stage.sizeToScene();
        }
    }

    private void renderTrack(PlaybackState p) {
        if (p == null || p.track() == null) {
            track.setText("Nothing playing");
            art.setImage(null);
            return;
        }
        track.setText(p.track().name() + (p.track().artists() == null ? "" : "\n" + p.track().artists()));
        if (p.track().artworkUrl() != null) {
            art.setImage(new Image(p.track().artworkUrl(), 80, 80, true, true, true));
        } else {
            art.setImage(null);
        }
    }

    private void restorePosition() {
        var s = ctx.settings();
        Rectangle2D primary = Screen.getPrimary().getVisualBounds();
        double x = s.widgetX != null ? s.widgetX : primary.getMaxX() - 340;
        double y = s.widgetY != null ? s.widgetY : primary.getMinY() + 24;
        if (Screen.getScreensForRectangle(x, y, 60, 30).isEmpty()) {
            x = primary.getMaxX() - 340;
            y = primary.getMinY() + 24;
        }
        stage.setX(x);
        stage.setY(y);
    }

    private void savePosition() {
        if (stage == null) {
            return;
        }
        double x = stage.getX(), y = stage.getY();
        ctx.updateSettings(s -> {
            s.widgetX = x;
            s.widgetY = y;
        });
    }

    public void refresh() {
        if (stage != null) {
            applySettings();
        }
    }
}
