package app.flowcue.app.ui.views;

import app.flowcue.app.AppContext;
import app.flowcue.app.AppPaths;
import app.flowcue.app.FlowCueApp;
import app.flowcue.app.ui.Ui;
import app.flowcue.app.ui.View;
import app.flowcue.music.MusicCapability;
import app.flowcue.music.MusicException;
import app.flowcue.music.MusicProvider;
import app.flowcue.platform.Platform;
import javafx.scene.Node;
import javafx.scene.control.TextArea;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.VBox;

import java.awt.Desktop;
import java.time.Duration;

/** Connection troubleshooting and a diagnostics summary that never includes credentials. */
public final class TroubleshootingView implements View {
    private final AppContext ctx;
    private final VBox root = new VBox(16);
    private final TextArea diag = new TextArea();

    public TroubleshootingView(AppContext ctx) {
        this.ctx = ctx;
        build();
    }

    @Override
    public String title() {
        return "Troubleshooting";
    }

    @Override
    public Node node() {
        return Ui.page(root);
    }

    @Override
    public void onShow() {
        runDiagnostics();
    }

    private void build() {
        diag.setEditable(false);
        diag.setPrefRowCount(14);
        diag.setWrapText(true);
        diag.setAccessibleText("Diagnostics");
        root.getChildren().addAll(Ui.label("Troubleshooting", "h1"),
                Ui.card(Ui.label("Music won't start", "h3"), Ui.label("""
                        \u2022 Focus always works even when music doesn't. You can keep studying.
                        \u2022 Spotify "no active device": open Spotify on your computer or phone and play anything once, then Lock In again.
                        \u2022 Spotify "Premium required": Spotify only allows playback control for Premium accounts.
                        \u2022 Spotify "not allowed for this developer app": add your account under User Management in the Spotify Developer Dashboard.
                        \u2022 Sign-in page says the redirect URI is invalid: the URI in your Spotify app must match exactly, e.g. http://127.0.0.1:8765/callback.
                        \u2022 Windows media session: install Python 3.12+ and run  py -m pip install winrt-Windows.Media.Control winrt-Windows.Foundation
                        \u2022 Wrong app resumed: choose the app explicitly under Music > Windows media session.""", "caption")),
                Ui.card(Ui.label("Distractions and shortcuts", "h3"), Ui.label("""
                        \u2022 Restrictions only run during focus. Take a Break or End Session lifts them instantly.
                        \u2022 Apps running as administrator can't be minimized by FlowCue (Windows protects them).
                        \u2022 A shortcut "already used by another app" must be changed in Settings > Desktop.""", "caption")),
                Ui.card(Ui.row(8, Ui.label("Diagnostics", "h3"), Ui.spacer(),
                                Ui.button("Test music connection", this::testMusic, "ghost"),
                                Ui.button("Refresh", this::runDiagnostics, "ghost"),
                                Ui.button("Copy", () -> {
                                    ClipboardContent c = new ClipboardContent();
                                    c.putString(diag.getText());
                                    Clipboard.getSystemClipboard().setContent(c);
                                }, "ghost"),
                                Ui.button("Open logs", () -> {
                                    try {
                                        Desktop.getDesktop().open(AppPaths.logs().toFile());
                                    } catch (Exception ignored) {
                                        // no desktop
                                    }
                                }, "ghost")),
                        diag, Ui.label("Diagnostics contain no tokens, passwords or listening history.", "caption")));
    }

    private void runDiagnostics() {
        Ui.then(ctx.async(() -> {
            StringBuilder sb = new StringBuilder();
            sb.append("FlowCue ").append(FlowCueApp.VERSION).append('\n');
            sb.append("OS: ").append(System.getProperty("os.name")).append(' ').append(System.getProperty("os.version")).append('\n');
            sb.append("Java: ").append(System.getProperty("java.version")).append(", JavaFX ")
                    .append(System.getProperty("javafx.version", "?")).append('\n');
            sb.append("Data folder: ").append(ctx.dataDir).append('\n');
            sb.append("Credential storage: ").append(ctx.secrets.description()).append('\n');
            sb.append("Platform features: ");
            for (Platform.Feature f : Platform.Feature.values()) {
                if (ctx.platform.supports(f)) {
                    sb.append(f.name().toLowerCase()).append(' ');
                }
            }
            sb.append('\n');
            MusicProvider p = ctx.music.activeProvider();
            sb.append("Music source: ").append(p.displayName()).append(" - ").append(p.status().state()).append(" (")
                    .append(p.status().detail()).append(")\n");
            sb.append("Capabilities: ").append(p.capabilities()).append('\n');
            sb.append("Spotify: ").append(ctx.music.spotify().status().detail()).append('\n');
            sb.append("Python tools: ").append(ctx.python().map(r -> "available (" + r.describe() + ")").orElse("not available (optional)")).append('\n');
            ctx.python().ifPresent(py -> {
                var r = py.run("ping", null, Duration.ofSeconds(10));
                sb.append("Python ping: ").append(r.ok() ? "ok" : r.error()).append('\n');
            });
            sb.append("Focus state: ").append(ctx.engine.state()).append('\n');
            sb.append("Restriction level: ").append(ctx.settings().restrictionLevel).append('\n');
            sb.append("Global shortcuts: ").append(ctx.settings().globalShortcuts ? "on" : "off").append('\n');
            return sb.toString();
        }), diag::setText, diag::setText);
    }

    private void testMusic() {
        diag.appendText("\nTesting music connection...\n");
        Ui.then(java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            MusicProvider p = ctx.music.activeProvider();
            if (!p.supports(MusicCapability.PLAYBACK_STATE)) {
                return p.displayName() + " can't report playback state; use the play button to test it.";
            }
            try {
                return p.playbackState().map(s -> "OK: " + (s.playing() ? "playing " : "paused ")
                        + (s.track() == null ? "" : s.track().name())
                        + (s.device() == null ? "" : " on " + s.device().name())).orElse("OK: connected, nothing loaded right now.");
            } catch (MusicException e) {
                return "Problem: " + e.reason().userMessage();
            }
        }, ctx.musicThread), r -> diag.appendText(r + "\n"), e -> diag.appendText(e + "\n"));
    }
}
