package app.flowcue.app.ui;

import app.flowcue.app.AppContext;
import app.flowcue.app.desktop.IconPainter;
import app.flowcue.app.service.Notifier;
import app.flowcue.core.focus.FocusState;
import app.flowcue.app.desktop.Images;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Stage;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/** Main window: sidebar navigation, banner area and the current view. */
public final class MainWindow {
    private final AppContext ctx;
    private final Stage stage;
    private final BorderPane root = new BorderPane();
    private final StackPane content = new StackPane();
    private final VBox sidebar = new VBox();
    private final HBox banner = new HBox(10);
    private final ToggleGroup nav = new ToggleGroup();
    private final Map<String, Supplier<View>> factories = new LinkedHashMap<>();
    private final Map<String, View> views = new LinkedHashMap<>();
    private final Map<String, ToggleButton> buttons = new LinkedHashMap<>();
    private View current;

    public MainWindow(AppContext ctx, Stage stage) {
        this.ctx = ctx;
        this.stage = stage;
    }

    public void register(String id, String label, String section, Supplier<View> factory) {
        factories.put(id, factory);
        if (section != null) {
            sidebar.getChildren().add(Ui.label(section, "nav-section"));
        }
        ToggleButton b = new ToggleButton(label);
        b.getStyleClass().setAll("nav-button");
        b.setToggleGroup(nav);
        b.setMaxWidth(Double.MAX_VALUE);
        b.setOnAction(e -> show(id));
        b.setAccessibleText(label);
        buttons.put(id, b);
        sidebar.getChildren().add(b);
    }

    public Stage stage() {
        return stage;
    }

    public void build() {
        Label brand = new Label("FlowCue");
        brand.getStyleClass().add("brand");
        javafx.scene.image.ImageView logo = new javafx.scene.image.ImageView(
                Images.icon(64, IconPainter.Variant.OFF));
        logo.setFitWidth(28);
        logo.setFitHeight(28);
        HBox brandRow = Ui.row(10, logo, brand);
        brandRow.setStyle("-fx-padding: 0 8 14 8;");
        sidebar.getChildren().add(0, brandRow);
        sidebar.getChildren().add(Ui.spacer());
        Label tagline = Ui.label("Your music. Your focus. Your flow.", "caption");
        tagline.setStyle("-fx-padding: 8;");
        sidebar.getChildren().add(tagline);
        sidebar.getStyleClass().add("sidebar");

        banner.getStyleClass().addAll("banner");
        banner.setVisible(false);
        banner.setManaged(false);
        ctx.notifier.bannerProperty().addListener((o, a, b) -> renderBanner(b));

        VBox center = new VBox(banner, content);
        center.setStyle("-fx-padding: 0;");
        javafx.scene.layout.VBox.setVgrow(content, javafx.scene.layout.Priority.ALWAYS);
        root.setLeft(sidebar);
        root.setCenter(center);

        Scene scene = new Scene(root, 1120, 760);
        Theme.register(scene, ctx.settings());
        stage.setScene(scene);
        stage.setTitle("FlowCue");
        stage.setMinWidth(860);
        stage.setMinHeight(600);
        for (int s : new int[]{16, 32, 48, 64, 128, 256}) {
            stage.getIcons().add(Images.icon(s, IconPainter.Variant.OFF));
        }
        restoreBounds();

        // keyboard: Ctrl+1..9 navigate, Ctrl+L lock in, Ctrl+B break, Ctrl+E end
        int i = 1;
        for (String id : factories.keySet()) {
            if (i <= 9) {
                KeyCode kc = KeyCode.getKeyCode(String.valueOf(i++));
                scene.getAccelerators().put(new KeyCodeCombination(kc, KeyCombination.SHORTCUT_DOWN), () -> show(id));
            }
        }
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.L, KeyCombination.SHORTCUT_DOWN), () -> {
            if (ctx.session.stateProperty().get() == FocusState.BREAK) {
                ctx.session.resumeFocus();
            } else {
                ctx.session.lockIn();
            }
        });
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.B, KeyCombination.SHORTCUT_DOWN),
                ctx.session::takeDefaultBreak);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.E, KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_DOWN),
                ctx.session::endSession);

        ctx.session.stateProperty().addListener((o, a, s) -> stage.setTitle(switch (s) {
            case OFF -> "FlowCue";
            case FOCUS -> "FlowCue \u00B7 Focusing";
            case BREAK -> "FlowCue \u00B7 On a break";
        }));
    }

    private void renderBanner(Notifier.Banner b) {
        banner.getChildren().clear();
        banner.getStyleClass().removeAll("info", "warn", "error", "success");
        if (b == null) {
            banner.setVisible(false);
            banner.setManaged(false);
            return;
        }
        banner.getStyleClass().add(switch (b.level()) {
            case INFO -> "info";
            case SUCCESS -> "success";
            case WARN -> "warn";
            case ERROR -> "error";
        });
        Label text = Ui.label(b.text());
        text.setAccessibleRole(javafx.scene.AccessibleRole.TEXT);
        banner.getChildren().add(text);
        banner.getChildren().add(Ui.spacer());
        if (b.actionLabel() != null && b.action() != null) {
            banner.getChildren().add(Ui.button(b.actionLabel(), () -> {
                b.action().run();
                ctx.notifier.clearBanner();
            }, "chip"));
        }
        Button close = Ui.iconButton("\u2715", "Dismiss message", ctx.notifier::clearBanner);
        close.getStyleClass().add("chip");
        banner.getChildren().add(close);
        banner.setStyle("-fx-padding: 10 32 10 32; -fx-alignment: center-left;");
        banner.setVisible(true);
        banner.setManaged(true);
    }

    public void show(String id) {
        View v = views.computeIfAbsent(id, k -> factories.get(k).get());
        if (current != null && current != v) {
            current.onHide();
        }
        current = v;
        content.getChildren().setAll(v.node());
        ToggleButton b = buttons.get(id);
        if (b != null) {
            b.setSelected(true);
        }
        v.onShow();
    }

    /** Minimal focus view hides navigation so only the essentials remain. */
    public void setMinimal(boolean on) {
        sidebar.setVisible(!on);
        sidebar.setManaged(!on);
    }

    public void refreshTheme() {
        Theme.applyAll(ctx.settings());
    }

    private void restoreBounds() {
        var s = ctx.settings();
        if (s.windowX != null && s.windowY != null && s.windowWidth != null && s.windowHeight != null
                && !Screen.getScreensForRectangle(s.windowX, s.windowY, Math.max(100, s.windowWidth), 50).isEmpty()) {
            stage.setX(s.windowX);
            stage.setY(s.windowY);
            stage.setWidth(Math.max(860, s.windowWidth));
            stage.setHeight(Math.max(600, s.windowHeight));
        }
        stage.setMaximized(s.windowMaximized);
    }

    public void saveBounds() {
        boolean max = stage.isMaximized();
        double x = stage.getX(), y = stage.getY(), w = stage.getWidth(), h = stage.getHeight();
        ctx.updateSettings(s -> {
            s.windowMaximized = max;
            if (!max && !Double.isNaN(x)) {
                s.windowX = x;
                s.windowY = y;
                s.windowWidth = w;
                s.windowHeight = h;
            }
        });
    }

    public void setPlayerVisible(boolean visible) {
        ctx.music.setPlayerVisible(visible);
    }

    public BorderPane root() {
        return root;
    }
}
