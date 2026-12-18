package app.flowcue.app.ui;

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Small factory helpers so views stay readable. */
public final class Ui {
    private Ui() {
    }

    public static Label label(String text, String... styles) {
        Label l = new Label(text);
        l.getStyleClass().addAll(styles);
        l.setWrapText(true);
        return l;
    }

    public static Button button(String text, Runnable action, String... styles) {
        Button b = new Button(text);
        b.getStyleClass().addAll(styles);
        b.setOnAction(e -> action.run());
        b.setAccessibleText(text);
        b.setMnemonicParsing(false);
        return b;
    }

    public static Button iconButton(String glyph, String accessibleName, Runnable action) {
        Button b = button(glyph, action, "icon");
        b.setAccessibleText(accessibleName);
        b.setTooltip(new Tooltip(accessibleName));
        return b;
    }

    public static VBox card(Node... children) {
        VBox v = new VBox(10, children);
        v.getStyleClass().add("card");
        return v;
    }

    public static VBox section(String title, String subtitle, Node... children) {
        VBox v = new VBox(10);
        v.getChildren().add(label(title, "h2"));
        if (subtitle != null) {
            v.getChildren().add(label(subtitle, "muted"));
        }
        v.getChildren().addAll(children);
        return v;
    }

    public static Region spacer() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        VBox.setVgrow(r, Priority.ALWAYS);
        return r;
    }

    public static HBox row(double spacing, Node... children) {
        HBox h = new HBox(spacing, children);
        h.setAlignment(Pos.CENTER_LEFT);
        return h;
    }

    public static ScrollPane page(Node content) {
        VBox wrap = new VBox(content);
        wrap.getStyleClass().add("content");
        wrap.setPadding(new Insets(28, 32, 28, 32));
        ScrollPane sp = new ScrollPane(wrap);
        sp.setFitToWidth(true);
        sp.getStyleClass().add("page-scroll");
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        return sp;
    }

    public static VBox stat(String caption, Label value) {
        value.getStyleClass().add("stat-value");
        VBox v = new VBox(2, label(caption, "caption"), value);
        v.getStyleClass().add("card");
        v.setMinWidth(150);
        HBox.setHgrow(v, Priority.ALWAYS);
        return v;
    }

    /** Destructive-action confirmation that states the consequences. Default button is Cancel. */
    public static boolean confirm(Window owner, String title, String consequences, String confirmLabel) {
        Alert a = new Alert(Alert.AlertType.WARNING);
        a.initOwner(owner);
        a.setTitle(title);
        a.setHeaderText(title);
        a.setContentText(consequences);
        ButtonType ok = new ButtonType(confirmLabel, ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);
        a.getButtonTypes().setAll(cancel, ok);
        ((Button) a.getDialogPane().lookupButton(cancel)).setDefaultButton(true);
        ((Button) a.getDialogPane().lookupButton(ok)).setDefaultButton(false);
        Theme.styleDialog(a.getDialogPane());
        Optional<ButtonType> r = a.showAndWait();
        return r.isPresent() && r.get() == ok;
    }

    public static void error(Window owner, String title, String message) {
        Alert a = new Alert(Alert.AlertType.ERROR, message, ButtonType.OK);
        a.initOwner(owner);
        a.setHeaderText(title);
        a.setTitle(title);
        Theme.styleDialog(a.getDialogPane());
        a.showAndWait();
    }

    public static void info(Window owner, String title, String message) {
        Alert a = new Alert(Alert.AlertType.INFORMATION, message, ButtonType.OK);
        a.initOwner(owner);
        a.setHeaderText(title);
        a.setTitle(title);
        Theme.styleDialog(a.getDialogPane());
        a.showAndWait();
    }

    /** Runs background work and delivers the result (or error message) on the FX thread. */
    public static <T> void then(CompletableFuture<T> f, Consumer<T> ok, Consumer<String> fail) {
        f.whenComplete((v, e) -> Platform.runLater(() -> {
            if (e == null) {
                try {
                    ok.accept(v);
                } catch (RuntimeException ex) {
                    java.util.logging.Logger.getLogger(Ui.class.getName()).log(java.util.logging.Level.WARNING,
                            "UI update failed", ex);
                }
            } else {
                Throwable c = e.getCause() != null ? e.getCause() : e;
                fail.accept(c.getMessage() == null ? "Something went wrong" : c.getMessage());
            }
        }));
    }
}
