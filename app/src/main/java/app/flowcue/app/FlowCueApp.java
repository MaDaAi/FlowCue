package app.flowcue.app;

import app.flowcue.app.desktop.FloatingWidget;
import app.flowcue.app.desktop.TrayManager;
import app.flowcue.app.service.Notifier;
import app.flowcue.app.ui.MainWindow;
import app.flowcue.app.ui.Theme;
import app.flowcue.app.ui.Ui;
import app.flowcue.app.ui.views.DashboardView;
import app.flowcue.app.ui.views.DistractionsView;
import app.flowcue.app.ui.views.HistoryView;
import app.flowcue.app.ui.views.InsightsView;
import app.flowcue.app.ui.views.MusicView;
import app.flowcue.app.ui.views.OnboardingDialog;
import app.flowcue.app.ui.views.ProfilesView;
import app.flowcue.app.ui.views.ProjectsView;
import app.flowcue.app.ui.views.SchedulesView;
import app.flowcue.app.ui.views.SettingsView;
import app.flowcue.app.ui.views.TasksView;
import app.flowcue.app.ui.views.TroubleshootingView;
import app.flowcue.core.focus.ActiveCheckpoint;
import app.flowcue.core.focus.FocusState;
import app.flowcue.core.util.Durations;
import app.flowcue.persistence.DatabaseException;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class FlowCueApp extends Application {
    private static final Logger LOG = Logger.getLogger(FlowCueApp.class.getName());
    public static final String VERSION = "0.1.0";

    private AppContext ctx;
    private MainWindow main;
    private TrayManager tray;
    private FloatingWidget widget;
    private Stage hiddenOwner;
    private boolean trayInstalled;
    private boolean quitting;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void init() {
        LoggingSetup.init(AppPaths.logs());
        LOG.info("FlowCue " + VERSION + " starting on " + System.getProperty("os.name") + ", Java "
                + System.getProperty("java.version"));
    }

    @Override
    public void start(Stage stage) {
        try {
            ctx = new AppContext(AppPaths.dataDir());
        } catch (DatabaseException e) {
            LOG.log(Level.SEVERE, "Cannot open database", e);
            Ui.error(null, "FlowCue can't open its data", e.getMessage()
                    + "\n\nYour data folder is " + AppPaths.dataDir());
            Platform.exit();
            return;
        }
        Platform.setImplicitExit(false);
        Theme.applyAll(ctx.settings());

        // hidden owner keeps the mini player out of the taskbar
        hiddenOwner = new Stage(StageStyle.UTILITY);
        hiddenOwner.setOpacity(0);
        hiddenOwner.setWidth(1);
        hiddenOwner.setHeight(1);
        hiddenOwner.setX(-10_000);

        main = new MainWindow(ctx, stage);
        widget = new FloatingWidget(ctx);
        main.register("focus", "Focus", null, () -> new DashboardView(ctx, main::setMinimal));
        main.register("music", "Music", null, () -> new MusicView(ctx));
        main.register("tasks", "Tasks", "PLAN", () -> new TasksView(ctx));
        main.register("projects", "Projects", null, () -> new ProjectsView(ctx));
        main.register("profiles", "Focus profiles", null, () -> new ProfilesView(ctx));
        main.register("schedule", "Schedule", null, () -> new SchedulesView(ctx));
        main.register("insights", "Insights", "REVIEW", () -> new InsightsView(ctx));
        main.register("history", "History", null, () -> new HistoryView(ctx));
        main.register("distractions", "Distractions", "SETUP", () -> new DistractionsView(ctx));
        main.register("settings", "Settings", null, () -> new SettingsView(ctx, this::applySettings, this::toggleWidget));
        main.register("help", "Troubleshooting", null, () -> new TroubleshootingView(ctx));
        main.build();
        main.show("focus");

        tray = new TrayManager(ctx, new TrayManager.Actions() {
            @Override
            public void openMain() {
                showMain();
            }

            @Override
            public void openSettings() {
                showMain();
                main.show("settings");
            }

            @Override
            public void toggleWidget() {
                FlowCueApp.this.toggleWidget();
            }

            @Override
            public void quit() {
                FlowCueApp.this.quit();
            }
        });
        trayInstalled = tray.install();

        stage.setOnCloseRequest(e -> {
            main.saveBounds();
            if (trayInstalled && ctx.settings().minimizeToTray) {
                e.consume();
                stage.hide();
                ctx.music.setPlayerVisible(widget.isShowing());
                if (!ctx.settings().onboardingComplete || ctx.engine.state() != FocusState.OFF) {
                    ctx.notifier.notify("FlowCue is still running", "Use the tray icon to control focus, or Quit from its menu.");
                }
            } else {
                e.consume();
                quit();
            }
        });
        stage.setOnShown(e -> ctx.music.setPlayerVisible(true));

        registerHotkeys();

        boolean minimized = Arrays.asList(getParameters().getRaw().toArray(new String[0])).contains("--minimized")
                || ctx.settings().startMinimized;
        if (minimized && trayInstalled) {
            ctx.music.setPlayerVisible(false);
        } else {
            stage.show();
        }
        if (ctx.settings().widgetEnabled) {
            hiddenOwner.show();
            widget.show(hiddenOwner);
        }
        if (ctx.databaseRecoveredFrom() != null) {
            ctx.notifier.banner("FlowCue's database was damaged and has been reset. The old file was kept at "
                    + ctx.databaseRecoveredFrom(), Notifier.Level.ERROR);
        }
        Platform.runLater(this::afterStart);
    }

    private void afterStart() {
        long readyMs = System.currentTimeMillis() - java.lang.management.ManagementFactory.getRuntimeMXBean().getStartTime();
        LOG.info("UI ready " + readyMs + " ms after process start");
        Optional<ActiveCheckpoint> cp = ctx.session.pendingRecovery();
        if (cp.isPresent()) {
            if (!ctx.settings().recoverSessions) {
                ctx.session.discardRecovery(cp.get());
            } else {
                askRecovery(cp.get());
            }
        }
        if (!ctx.settings().onboardingComplete && main.stage().isShowing()) {
            new OnboardingDialog(ctx, main.stage(), this::applySettings).showAndWait();
            main.show("focus");
        }
    }

    private void askRecovery(ActiveCheckpoint cp) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION);
        if (main.stage().isShowing()) {
            a.initOwner(main.stage());
        }
        a.setTitle("Resume your session?");
        a.setHeaderText("FlowCue closed while you were " + (cp.state() == FocusState.BREAK ? "on a break" : "focusing"));
        a.setContentText("You had " + Durations.humanMillis(cp.focusMillis()) + " of focus recorded. "
                + "Time while FlowCue was closed isn't counted.");
        ButtonType resume = new ButtonType("Resume session", ButtonBar.ButtonData.OK_DONE);
        ButtonType end = new ButtonType("End and save", ButtonBar.ButtonData.CANCEL_CLOSE);
        a.getButtonTypes().setAll(end, resume);
        Theme.styleDialog(a.getDialogPane());
        Optional<ButtonType> r = a.showAndWait();
        if (r.isPresent() && r.get() == resume) {
            ctx.session.recover(cp);
        } else {
            ctx.session.discardRecovery(cp);
        }
    }

    void registerHotkeys() {
        ctx.platform.hotkeys().unregisterAll();
        if (!ctx.settings().globalShortcuts || !ctx.platform.hotkeys().isSupported()) {
            return;
        }
        Map<String, String> failures = ctx.platform.hotkeys().register(ctx.settings().shortcuts, action ->
                Platform.runLater(() -> {
                    switch (action) {
                        case "toggleFocus" -> ctx.session.toggleFocus();
                        case "takeBreak" -> {
                            if (ctx.engine.state() == FocusState.FOCUS) {
                                ctx.session.takeDefaultBreak();
                            } else if (ctx.engine.state() == FocusState.BREAK) {
                                ctx.session.resumeFocus();
                            }
                        }
                        case "endSession" -> ctx.session.endSession();
                        case "playPause" -> ctx.music.togglePlayPause();
                        case "toggleWidget" -> toggleWidget();
                        case "openApp" -> showMain();
                        default -> { }
                    }
                }));
        if (!failures.isEmpty()) {
            ctx.notifier.banner("Some shortcuts couldn't be set: " + String.join("; ", failures.values()),
                    Notifier.Level.WARN);
        }
    }

    private void applySettings() {
        Theme.applyAll(ctx.settings());
        registerHotkeys();
        widget.refresh();
        ctx.music.reconfigure();
    }

    private void toggleWidget() {
        if (!hiddenOwner.isShowing()) {
            hiddenOwner.show();
        }
        widget.toggle(hiddenOwner);
    }

    private void showMain() {
        Stage s = main.stage();
        if (!s.isShowing()) {
            s.show();
        }
        s.setIconified(false);
        s.toFront();
        s.requestFocus();
    }

    private void quit() {
        if (quitting) {
            return;
        }
        if (ctx.engine.state() != FocusState.OFF && main.stage().isShowing()) {
            boolean ok = Ui.confirm(main.stage(), "Quit while a session is running?",
                    "Your session will be saved and you can resume it next time you open FlowCue. "
                            + "Time while FlowCue is closed isn't counted.", "Quit");
            if (!ok) {
                return;
            }
        }
        quitting = true;
        if (main.stage().isShowing()) {
            main.saveBounds();
        }
        tray.remove();
        Platform.exit();
    }

    @Override
    public void stop() {
        if (ctx != null) {
            LOG.info("FlowCue shutting down");
            ctx.close();
        }
        System.exit(0);
    }
}
