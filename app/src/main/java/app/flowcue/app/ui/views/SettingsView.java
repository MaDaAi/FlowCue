package app.flowcue.app.ui.views;

import app.flowcue.app.AppContext;
import app.flowcue.app.FlowCueApp;
import app.flowcue.app.ui.Ui;
import app.flowcue.app.ui.View;
import app.flowcue.core.focus.SessionMode;
import app.flowcue.core.focus.SleepBehavior;
import app.flowcue.core.model.FocusProfile;
import app.flowcue.core.settings.AppSettings;
import app.flowcue.core.settings.ThemeMode;
import app.flowcue.platform.Platform;
import javafx.scene.Node;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

import java.awt.Desktop;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

/** All preferences, grouped as in the product spec. Every change is saved immediately. */
public final class SettingsView implements View {
    private final AppContext ctx;
    private final Runnable apply;
    private final Runnable toggleWidget;
    private final VBox root = new VBox(16);

    public SettingsView(AppContext ctx, Runnable apply, Runnable toggleWidget) {
        this.ctx = ctx;
        this.apply = apply;
        this.toggleWidget = toggleWidget;
        build();
    }

    @Override
    public String title() {
        return "Settings";
    }

    @Override
    public Node node() {
        return Ui.page(root);
    }

    private void build() {
        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getTabs().addAll(tab("General", general()), tab("Appearance", appearance()), tab("Focus", focus()),
                tab("Desktop", desktop()), tab("Privacy & data", privacy()), tab("About", about()));
        root.getChildren().addAll(Ui.label("Settings", "h1"),
                Ui.label("Music and distraction settings live on their own screens.", "muted"), tabs);
    }

    private static Tab tab(String name, Node content) {
        VBox box = new VBox(14, content);
        box.setStyle("-fx-padding: 16 0 0 0;");
        return new Tab(name, box);
    }

    // ---------------------------------------------------------------- helpers

    private CheckBox check(String label, Function<AppSettings, Boolean> get, BiConsumer<AppSettings, Boolean> set) {
        CheckBox cb = new CheckBox(label);
        cb.setSelected(get.apply(ctx.settings()));
        cb.setOnAction(e -> {
            ctx.updateSettings(s -> set.accept(s, cb.isSelected()));
            apply.run();
        });
        return cb;
    }

    private Spinner<Integer> spinner(int min, int max, int step, Function<AppSettings, Integer> get,
                                     BiConsumer<AppSettings, Integer> set) {
        Spinner<Integer> sp = new Spinner<>(min, max, get.apply(ctx.settings()), step);
        sp.setEditable(true);
        sp.setPrefWidth(100);
        sp.valueProperty().addListener((o, a, v) -> {
            if (v != null) {
                ctx.updateSettings(s -> set.accept(s, v));
            }
        });
        return sp;
    }

    private <T> ComboBox<T> combo(T[] values, T current, Consumer<T> set) {
        ComboBox<T> c = new ComboBox<>();
        c.getItems().setAll(values);
        c.setValue(current);
        c.setOnAction(e -> {
            set.accept(c.getValue());
            apply.run();
        });
        return c;
    }

    private static GridPane grid() {
        GridPane g = new GridPane();
        g.setHgap(14);
        g.setVgap(10);
        return g;
    }

    // ---------------------------------------------------------------- tabs

    private Node general() {
        AppSettings s = ctx.settings();
        GridPane g = grid();
        int r = 0;
        boolean startupOk = ctx.platform.supports(Platform.Feature.LAUNCH_AT_STARTUP);
        CheckBox startup = new CheckBox("Launch FlowCue when I sign in");
        startup.setSelected(startupOk && ctx.platform.startup().isEnabled());
        startup.setDisable(!startupOk);
        startup.setOnAction(e -> {
            boolean ok = ctx.platform.startup().setEnabled(startup.isSelected(), ctx.settings().startMinimized);
            if (!ok) {
                startup.setSelected(!startup.isSelected());
                Ui.error(root.getScene().getWindow(), "Couldn't change startup", "Windows refused the change.");
            } else {
                ctx.updateSettings(x -> x.launchAtStartup = startup.isSelected());
            }
        });
        g.add(startup, 0, r++, 2, 1);
        if (!startupOk) {
            g.add(Ui.label(ctx.platform.startup().unsupportedReason(), "caption"), 0, r++, 2, 1);
        }
        g.add(check("Start minimized to the tray", x -> x.startMinimized, (x, v) -> x.startMinimized = v), 0, r++, 2, 1);
        g.add(check("Closing the window keeps FlowCue running in the tray", x -> x.minimizeToTray, (x, v) -> x.minimizeToTray = v), 0, r++, 2, 1);
        g.add(check("Offer to resume a session interrupted by a crash or restart", x -> x.recoverSessions, (x, v) -> x.recoverSessions = v), 0, r++, 2, 1);

        ComboBox<FocusProfile> def = new ComboBox<>();
        Ui.then(ctx.async(() -> ctx.store.profiles.all()), list -> {
            def.getItems().setAll(list);
            list.stream().filter(FocusProfile::isDefault).findFirst().ifPresent(def::setValue);
        }, e -> { });
        def.setOnAction(e -> {
            FocusProfile p = def.getValue();
            if (p != null && !p.isDefault()) {
                ctx.async(() -> ctx.store.profiles.save(p.withDefault(true)));
                ctx.updateSettings(x -> x.defaultProfileId = p.id());
            }
        });
        g.addRow(r++, Ui.label("Default focus profile"), def);

        ComboBox<String> label = new ComboBox<>();
        label.getItems().setAll("Lock In", "Start Focus", "Enter Flow", "Begin Session");
        label.setValue(s.lockInLabel);
        label.setOnAction(e -> ctx.updateSettings(x -> x.lockInLabel = label.getValue()));
        g.addRow(r, Ui.label("Start button label"), label);
        return g;
    }

    private Node appearance() {
        AppSettings s = ctx.settings();
        GridPane g = grid();
        g.addRow(0, Ui.label("Theme"), combo(ThemeMode.values(), s.theme, v -> ctx.updateSettings(x -> x.theme = v)));
        ColorPicker accent = new ColorPicker(Color.web(s.accentColor));
        accent.setOnAction(e -> {
            ctx.updateSettings(x -> x.accentColor = ProjectsView.hex(accent.getValue()));
            apply.run();
        });
        var reset = Ui.button("Default", () -> {
            accent.setValue(Color.web("#A7E8BC"));
            ctx.updateSettings(x -> x.accentColor = "#A7E8BC");
            apply.run();
        }, "ghost", "chip");
        g.addRow(1, Ui.label("Accent colour"), Ui.row(8, accent, reset));
        Slider scale = new Slider(0.8, 1.6, s.fontScale);
        scale.setMajorTickUnit(0.2);
        scale.setShowTickLabels(true);
        scale.setAccessibleText("Text size");
        scale.valueChangingProperty().addListener((o, a, ch) -> {
            if (!ch) {
                ctx.updateSettings(x -> x.fontScale = Math.round(scale.getValue() * 10) / 10.0);
                apply.run();
            }
        });
        g.addRow(2, Ui.label("Text size"), scale);
        g.add(check("Reduce motion", x -> x.reducedMotion, (x, v) -> x.reducedMotion = v), 0, 3, 2, 1);
        g.add(Ui.label("FlowCue uses almost no animation; this turns off the little that remains.", "caption"), 0, 4, 2, 1);
        return g;
    }

    private Node focus() {
        AppSettings s = ctx.settings();
        GridPane g = grid();
        int r = 0;
        g.addRow(r++, Ui.label("Default timer"), combo(SessionMode.values(), s.defaultMode, v -> ctx.updateSettings(x -> x.defaultMode = v)));
        g.addRow(r++, Ui.label("Default focus length (min)"), spinner(1, 720, 5, x -> x.focusMinutes, (x, v) -> x.focusMinutes = v));
        g.addRow(r++, Ui.label("Default break length (min)"), spinner(1, 240, 1, x -> x.breakMinutes, (x, v) -> x.breakMinutes = v));
        g.add(check("Resume focus automatically when a timed break ends", x -> x.autoResume, (x, v) -> x.autoResume = v), 0, r++, 2, 1);
        g.add(Ui.label("Pomodoro", "h3"), 0, r++, 2, 1);
        g.addRow(r++, Ui.label("Focus block (min)"), spinner(1, 240, 5, x -> x.pomodoroFocus, (x, v) -> x.pomodoroFocus = v));
        g.addRow(r++, Ui.label("Short break (min)"), spinner(1, 120, 1, x -> x.pomodoroShortBreak, (x, v) -> x.pomodoroShortBreak = v));
        g.addRow(r++, Ui.label("Long break (min)"), spinner(1, 240, 5, x -> x.pomodoroLongBreak, (x, v) -> x.pomodoroLongBreak = v));
        g.addRow(r++, Ui.label("Blocks before a long break"), spinner(1, 12, 1, x -> x.pomodoroBlocks, (x, v) -> x.pomodoroBlocks = v));
        g.add(check("Start breaks and the next block automatically", x -> x.pomodoroAutoBreaks, (x, v) -> x.pomodoroAutoBreaks = v), 0, r++, 2, 1);
        g.add(Ui.label("Sleep and reminders", "h3"), 0, r++, 2, 1);
        g.addRow(r++, Ui.label("When the computer sleeps"), combo(SleepBehavior.values(), s.sleepBehavior,
                v -> ctx.updateSettings(x -> x.sleepBehavior = v)));
        g.add(check("Ask \"What are you working on?\" when I Lock In", x -> x.intentionPrompt, (x, v) -> x.intentionPrompt = v), 0, r++, 2, 1);
        g.add(check("Show notifications (break over, block complete, reminders)", x -> x.focusNotifications, (x, v) -> x.focusNotifications = v), 0, r++, 2, 1);
        g.add(check("Play a soft chime when focus starts", x -> x.activationSound, (x, v) -> x.activationSound = v), 0, r++, 2, 1);
        g.addRow(r++, Ui.label("Suggest a break after (min, 0 = never)"),
                spinner(0, 600, 15, x -> x.longFocusReminderMinutes, (x, v) -> x.longFocusReminderMinutes = v));
        return g;
    }

    private Node desktop() {
        AppSettings s = ctx.settings();
        VBox box = new VBox(12);
        box.getChildren().add(Ui.label("Mini player", "h3"));
        box.getChildren().add(Ui.row(8, Ui.button("Show / hide mini player", toggleWidget, "ghost")));
        box.getChildren().add(check("Keep the mini player on top of other windows", x -> x.widgetAlwaysOnTop, (x, v) -> x.widgetAlwaysOnTop = v));
        box.getChildren().add(check("Expanded mini player (track and artwork)", x -> x.widgetExpanded, (x, v) -> x.widgetExpanded = v));
        Slider opacity = new Slider(0.3, 1.0, s.widgetOpacity);
        opacity.setAccessibleText("Mini player opacity");
        opacity.valueChangingProperty().addListener((o, a, ch) -> {
            if (!ch) {
                ctx.updateSettings(x -> x.widgetOpacity = opacity.getValue());
                apply.run();
            }
        });
        box.getChildren().add(Ui.row(8, Ui.label("Opacity"), opacity));
        box.getChildren().add(Ui.label("Click-through isn't available: JavaFX has no supported way to make a window ignore clicks.", "caption"));

        box.getChildren().add(Ui.label("Global shortcuts", "h3"));
        boolean supported = ctx.platform.hotkeys().isSupported();
        CheckBox enable = check("Enable global shortcuts (work even when FlowCue isn't focused)",
                x -> x.globalShortcuts, (x, v) -> x.globalShortcuts = v);
        enable.setDisable(!supported);
        box.getChildren().add(enable);
        if (!supported) {
            box.getChildren().add(Ui.label("Not supported on this platform yet.", "caption"));
        }
        GridPane g = grid();
        Map<String, String> names = Map.of("toggleFocus", "Lock In / End session", "takeBreak", "Take a break / Resume",
                "endSession", "End session", "playPause", "Play / pause music", "toggleWidget", "Show / hide mini player",
                "openApp", "Open FlowCue");
        int r = 0;
        for (String key : AppSettings.defaultShortcuts().keySet()) {
            TextField f = new TextField(s.shortcuts.getOrDefault(key, ""));
            f.setPromptText("e.g. Ctrl+Alt+F (blank = off)");
            f.setAccessibleText(names.get(key) + " shortcut");
            f.focusedProperty().addListener((o, was, now) -> {
                if (!now) {
                    String v = f.getText().strip();
                    if (!v.isEmpty() && app.flowcue.platform.HotkeyParser.parse(v).isEmpty()) {
                        f.setStyle("-fx-border-color: -fc-error;");
                        return;
                    }
                    f.setStyle(null);
                    ctx.updateSettings(x -> x.shortcuts.put(key, v));
                    apply.run();
                }
            });
            g.addRow(r++, Ui.label(names.get(key)), f);
        }
        box.getChildren().add(g);
        box.getChildren().add(Ui.label("Shortcuts need Ctrl, Alt or Win. Combinations like Alt+F4 or Ctrl+C are refused, and "
                + "FlowCue tells you when another app already uses one. In the window: Ctrl+L Lock In, Ctrl+B break, "
                + "Ctrl+Shift+E end, Ctrl+1-9 switch screens.", "caption"));
        return box;
    }

    private Node privacy() {
        VBox box = new VBox(12);
        box.getChildren().add(Ui.label("Everything FlowCue records stays on this computer, in " + ctx.dataDir
                + ". There's no account and no telemetry. When you connect Spotify, FlowCue talks directly to Spotify's "
                + "servers to read and control playback.", "muted"));
        box.getChildren().add(Ui.label("Credentials: " + ctx.secrets.description(), "caption"));
        CheckBox telemetry = new CheckBox("Send anonymous usage statistics");
        telemetry.setSelected(false);
        telemetry.setDisable(true);
        box.getChildren().addAll(telemetry, Ui.label("FlowCue has no telemetry, so this stays off.", "caption"));
        box.getChildren().add(Ui.row(8,
                Ui.button("Open data folder", () -> open(ctx.dataDir.toFile()), "ghost"),
                Ui.button("Disconnect Spotify", () -> {
                    if (Ui.confirm(root.getScene().getWindow(), "Disconnect Spotify?",
                            "FlowCue forgets its Spotify sign-in on this computer.", "Disconnect")) {
                        ctx.music.disconnectSpotify();
                    }
                }, "ghost")));
        box.getChildren().add(Ui.label("Delete data", "h3"));
        box.getChildren().add(Ui.row(8,
                Ui.button("Delete session history", this::deleteHistory, "danger"),
                Ui.button("Reset preferences", this::resetPrefs, "danger"),
                Ui.button("Delete all my data", this::deleteAll, "danger")));
        box.getChildren().add(Ui.label("To export your data, use History > Export.", "caption"));
        return box;
    }

    private void deleteHistory() {
        if (Ui.confirm(root.getScene().getWindow(), "Delete all session history?",
                "Every recorded focus session and break is permanently removed, and insights start from zero. Tasks, "
                        + "projects, profiles and settings are kept. This can't be undone.", "Delete history")) {
            Ui.then(ctx.async(ctx.store.sessions::deleteAllHistory), n -> {
                ctx.session.refreshToday();
                Ui.info(root.getScene().getWindow(), "Deleted", n + " session(s) deleted.");
            }, err -> Ui.error(root.getScene().getWindow(), "Couldn't delete", err));
        }
    }

    private void resetPrefs() {
        if (Ui.confirm(root.getScene().getWindow(), "Reset preferences?",
                "All settings go back to their defaults, including music and shortcut settings. Your history, tasks and "
                        + "projects are kept. You'll see the welcome steps again.", "Reset")) {
            ctx.updateSettings(s -> {
                AppSettings d = new AppSettings();
                for (java.lang.reflect.Field f : AppSettings.class.getFields()) {
                    try {
                        f.set(s, f.get(d));
                    } catch (IllegalAccessException ignored) {
                        // public fields only
                    }
                }
            });
            apply.run();
        }
    }

    private void deleteAll() {
        if (ctx.engine.state() != app.flowcue.core.focus.FocusState.OFF) {
            Ui.error(root.getScene().getWindow(), "End your session first", "Finish the current focus session before deleting all data.");
            return;
        }
        if (Ui.confirm(root.getScene().getWindow(), "Delete all your FlowCue data?",
                "This permanently deletes every session, task, project, profile, rule, schedule, goal and setting on this "
                        + "computer, and the stored Spotify sign-in. Built-in profiles are recreated. Export first if you want "
                        + "a copy. This can't be undone.", "Delete everything")) {
            Ui.then(ctx.async(() -> {
                ctx.store.deleteAllPersonalData();
                ctx.secrets.clear();
                return true;
            }), x -> {
                ctx.updateSettings(s -> {
                    AppSettings d = new AppSettings();
                    for (java.lang.reflect.Field f : AppSettings.class.getFields()) {
                        try {
                            f.set(s, f.get(d));
                        } catch (IllegalAccessException ignored) {
                            // public fields only
                        }
                    }
                });
                ctx.music.disconnectSpotify();
                ctx.session.refreshToday();
                apply.run();
                Ui.info(root.getScene().getWindow(), "All data deleted", "FlowCue has been reset.");
            }, err -> Ui.error(root.getScene().getWindow(), "Couldn't delete everything", err));
        }
    }

    private Node about() {
        VBox box = new VBox(10);
        box.getChildren().addAll(Ui.label("FlowCue " + FlowCueApp.VERSION, "h2"),
                Ui.label("Your music. Your focus. Your flow.", "muted"),
                Ui.label("Java " + System.getProperty("java.version") + " \u00B7 JavaFX " + System.getProperty("javafx.version", "?")
                        + " \u00B7 " + ctx.platform.name(), "caption"),
                Ui.label("Platform features available here:", "h3"));
        for (Platform.Feature f : Platform.Feature.values()) {
            boolean on = ctx.platform.supports(f) || (f == Platform.Feature.MEDIA_SESSIONS && ctx.python().isPresent()
                    && ctx.platform.name().equals("Windows"));
            box.getChildren().add(Ui.label((on ? "\u2713 " : "\u2715 ") + f.name().replace('_', ' ').toLowerCase(), "caption"));
        }
        Label licences = Ui.label("""
                Open-source components: OpenJFX (GPLv2 with Classpath Exception), Jackson (Apache 2.0), SQLite JDBC \
                (Apache 2.0), SQLite (public domain), JNA (Apache 2.0 / LGPL 2.1). Full notices are in \
                THIRD_PARTY_NOTICES.md. Updates are published on GitHub Releases; FlowCue does not update itself.""", "caption");
        box.getChildren().addAll(Ui.label("Licences and updates", "h3"), licences,
                Ui.row(8, Ui.button("Privacy policy", () -> browse("https://github.com/MaDaAi/FlowCue/blob/main/docs/PRIVACY.md"), "ghost"),
                        Ui.button("Terms", () -> browse("https://github.com/MaDaAi/FlowCue/blob/main/docs/TERMS.md"), "ghost"),
                        Ui.button("Releases", () -> browse("https://github.com/MaDaAi/FlowCue/releases"), "ghost")));
        return box;
    }

    private static void open(java.io.File f) {
        try {
            Desktop.getDesktop().open(f);
        } catch (Exception ignored) {
            // no desktop integration
        }
    }

    private static void browse(String url) {
        try {
            Desktop.getDesktop().browse(java.net.URI.create(url));
        } catch (Exception ignored) {
            // no browser
        }
    }
}
