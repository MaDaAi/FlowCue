package app.flowcue.app.ui.views;

import app.flowcue.app.AppContext;
import app.flowcue.app.ui.PlayerPane;
import app.flowcue.app.ui.Ui;
import app.flowcue.app.ui.View;
import app.flowcue.core.focus.FocusSnapshot;
import app.flowcue.core.focus.FocusState;
import app.flowcue.core.focus.SessionMode;
import app.flowcue.core.focus.SessionRecord;
import app.flowcue.core.focus.SessionSummary;
import app.flowcue.core.model.FocusProfile;
import app.flowcue.core.model.Project;
import app.flowcue.core.model.TaskItem;
import app.flowcue.core.util.Durations;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/** The home screen: one obvious way to start focusing. */
public final class DashboardView implements View {
    private final AppContext ctx;
    private final Consumer<Boolean> minimalMode;
    private final VBox root = new VBox(18);
    private final VBox hero = new VBox(14);
    private final Label pill = new Label();
    private final Label timer = Ui.label("00:00", "timer");
    private final Label sub = Ui.label("", "timer-sub");
    private final HBox actions = new HBox(10);
    private final FlowPane presets = new FlowPane(8, 8);
    private final ComboBox<FocusProfile> profileBox = new ComboBox<>();
    private final ComboBox<TaskItem> taskBox = new ComboBox<>();
    private final Label todayFocus = new Label("0m");
    private final Label todaySessions = new Label("0");
    private final Label restriction = Ui.label("", "caption");
    private FocusState renderedState;
    private boolean minimal;

    public DashboardView(AppContext ctx, Consumer<Boolean> minimalMode) {
        this.ctx = ctx;
        this.minimalMode = minimalMode;
        build();
    }

    @Override
    public String title() {
        return "Focus";
    }

    @Override
    public Node node() {
        return Ui.page(root);
    }

    private void build() {
        pill.getStyleClass().add("state-pill");
        timer.setAccessibleText("Focus timer");
        hero.getStyleClass().add("hero");
        hero.setAlignment(Pos.CENTER);
        actions.setAlignment(Pos.CENTER);
        presets.setAlignment(Pos.CENTER);
        restriction.setAlignment(Pos.CENTER);
        hero.getChildren().addAll(pill, timer, sub, actions, presets, restriction);

        profileBox.setPromptText("Focus profile");
        profileBox.setAccessibleText("Focus profile");
        profileBox.setOnAction(e -> {
            FocusProfile p = profileBox.getValue();
            if (p != null && p != ctx.session.activeProfileProperty().get()) {
                ctx.session.activeProfileProperty().set(p);
                ctx.updateSettings(s -> s.lastProfileId = p.id());
            }
        });
        ctx.session.activeProfileProperty().addListener((o, a, p) -> {
            if (p != null && profileBox.getValue() != p) {
                profileBox.getItems().stream().filter(x -> x.id() == p.id()).findFirst().ifPresent(profileBox::setValue);
            }
            renderPresets();
            render(ctx.session.snapshotProperty().get());
        });

        taskBox.setPromptText("No task (optional)");
        taskBox.setAccessibleText("Current task");
        taskBox.setMaxWidth(Double.MAX_VALUE);
        taskBox.setOnAction(e -> {
            TaskItem t = taskBox.getValue();
            if (ctx.session.stateProperty().get() != FocusState.OFF) {
                ctx.session.attachTask(t == null ? null : t.id(), t == null ? null : t.projectId());
            }
        });
        HBox.setHgrow(taskBox, Priority.ALWAYS);
        Button clearTask = Ui.button("Clear", () -> taskBox.setValue(null), "ghost", "chip");

        VBox today = Ui.stat("Focus today", todayFocus);
        VBox sessions = Ui.stat("Sessions today", todaySessions);
        todayFocus.textProperty().bind(javafx.beans.binding.Bindings.createStringBinding(() -> {
            FocusSnapshot s = ctx.session.snapshotProperty().get();
            long live = s == null || s.state() == FocusState.OFF ? 0 : s.focusElapsed().toMillis();
            return Durations.humanMillis(ctx.session.todayFocusMillisProperty().get() + live);
        }, ctx.session.todayFocusMillisProperty(), ctx.session.snapshotProperty()));
        todaySessions.textProperty().bind(ctx.session.todaySessionsProperty().asString());

        VBox profileCard = Ui.card(Ui.label("Profile", "caption"), profileBox);
        profileCard.setMinWidth(180);
        HBox statsRow = new HBox(12, today, sessions, profileCard);

        VBox taskCard = Ui.card(Ui.label("Working on", "caption"), Ui.row(8, taskBox, clearTask));

        PlayerPane player = new PlayerPane(ctx, false);

        root.getChildren().addAll(Ui.row(10, Ui.label("Focus", "h1"), Ui.spacer(),
                        Ui.button("Minimal view", this::toggleMinimal, "ghost", "chip")),
                hero, statsRow, taskCard, player);

        ctx.session.snapshotProperty().addListener((o, a, s) -> render(s));
        ctx.session.lastSummaryProperty().addListener((o, a, s) -> {
            if (s != null) {
                showSummary(s);
            }
        });
        ctx.distractions.activeProperty().addListener((o, a, b) -> renderRestriction());
        render(ctx.session.snapshotProperty().get());
    }

    @Override
    public void onShow() {
        ctx.session.refreshToday();
        Ui.then(ctx.async(() -> new Object[]{ctx.store.profiles.all(), ctx.store.tasks.all(false)}), data -> {
            @SuppressWarnings("unchecked") List<FocusProfile> profiles = (List<FocusProfile>) data[0];
            @SuppressWarnings("unchecked") List<TaskItem> tasks = (List<TaskItem>) data[1];
            profileBox.getItems().setAll(profiles);
            FocusProfile active = ctx.session.activeProfileProperty().get();
            if (active != null) {
                profiles.stream().filter(p -> p.id() == active.id()).findFirst().ifPresent(profileBox::setValue);
            }
            TaskItem sel = taskBox.getValue();
            taskBox.getItems().setAll(tasks);
            if (sel != null) {
                tasks.stream().filter(t -> t.id() == sel.id()).findFirst().ifPresentOrElse(taskBox::setValue, () -> taskBox.setValue(null));
            }
        }, err -> { });
        ctx.music.refreshNowPlaying();
    }

    private void toggleMinimal() {
        minimal = !minimal;
        minimalMode.accept(minimal);
    }

    // ------------------------------------------------------------------ rendering

    private void render(FocusSnapshot s) {
        if (s == null) {
            return;
        }
        FocusState st = s.state();
        hero.getStyleClass().removeAll("focus", "break");
        pill.getStyleClass().removeAll("off", "focus", "break");
        switch (st) {
            case OFF -> {
                pill.setText("\u25CB  Off");
                pill.getStyleClass().add("off");
                timer.setText("00:00");
                FocusProfile p = ctx.session.activeProfileProperty().get();
                sub.setText(p == null ? "Ready when you are" : "Ready \u00B7 " + p.name() + " \u00B7 " + p.mode().label());
            }
            case FOCUS -> {
                hero.getStyleClass().add("focus");
                pill.setText("\u25CF  Focusing");
                pill.getStyleClass().add("focus");
                Duration remaining = s.focusRemaining();
                timer.setText(remaining != null ? Durations.clock(remaining) : Durations.clock(s.focusElapsed()));
                String mode = s.config() == null ? "" : s.config().mode().label();
                String extra = remaining != null ? "remaining \u00B7 " + Durations.human(s.focusElapsed()) + " focused"
                        : "focused";
                if (s.config() != null && s.config().mode() == SessionMode.POMODORO) {
                    extra += " \u00B7 block " + (s.completedBlocks() + 1);
                }
                sub.setText(mode + " \u00B7 " + extra + (s.config() != null && s.config().intention() != null
                        ? " \u00B7 \u201C" + s.config().intention() + "\u201D" : ""));
            }
            case BREAK -> {
                hero.getStyleClass().add("break");
                pill.setText("\u275A\u275A  On a break");
                pill.getStyleClass().add("break");
                Duration remaining = s.breakRemaining();
                timer.setText(remaining != null ? Durations.clock(remaining) : Durations.clock(s.currentBreakElapsed()));
                sub.setText((remaining != null ? "break remaining" : "unlimited break")
                        + " \u00B7 " + Durations.human(s.focusElapsed()) + " focused so far \u00B7 music: "
                        + breakMusicLabel());
            }
        }
        timer.setAccessibleText((st == FocusState.BREAK ? "Break timer " : "Focus timer ") + timer.getText());
        if (st != renderedState) {
            renderedState = st;
            renderActions(st);
            renderPresets();
            renderRestriction();
        }
    }

    private String breakMusicLabel() {
        FocusProfile p = ctx.session.sessionProfile();
        return (p != null ? p.breakMusic() : ctx.settings().breakMusic).toString().toLowerCase();
    }

    private void renderActions(FocusState st) {
        actions.getChildren().clear();
        switch (st) {
            case OFF -> {
                Button lock = Ui.button(ctx.settings().lockInLabel, this::lockIn, "primary", "lock-in");
                lock.setDefaultButton(true);
                lock.setAccessibleHelp("Starts a focus session and resumes your music");
                actions.getChildren().add(lock);
            }
            case FOCUS -> {
                MenuButton brk = breakMenu("Take a Break");
                brk.getStyleClass().add("break-btn");
                actions.getChildren().addAll(
                        Ui.button("Take a Break", ctx.session::takeDefaultBreak, "break-btn"), brk,
                        Ui.button("End Session", ctx.session::endSession, "ghost"));
                brk.setText("\u25BE");
                brk.setAccessibleText("Choose break length");
            }
            case BREAK -> {
                Button resume = Ui.button("Resume Focus", ctx.session::resumeFocus, "primary", "lock-in");
                resume.setDefaultButton(true);
                MenuButton change = breakMenu("Change break");
                change.getStyleClass().add("ghost");
                actions.getChildren().addAll(resume,
                        Ui.button("+5 min", () -> ctx.session.extendBreak(Duration.ofMinutes(5)), "ghost"),
                        change, Ui.button("End Session", ctx.session::endSession, "ghost"));
            }
        }
    }

    private MenuButton breakMenu(String text) {
        MenuButton mb = new MenuButton(text);
        boolean onBreak = ctx.session.stateProperty().get() == FocusState.BREAK;
        for (int m : new int[]{5, 10, 15, 20}) {
            MenuItem mi = new MenuItem(m + " minutes");
            mi.setOnAction(e -> breakAction(onBreak, Duration.ofMinutes(m)));
            mb.getItems().add(mi);
        }
        MenuItem custom = new MenuItem("Custom...");
        custom.setOnAction(e -> askMinutes("Break length", "Minutes (1-240):").ifPresent(m ->
                breakAction(onBreak, Duration.ofMinutes(m))));
        MenuItem unlimited = new MenuItem("Unlimited");
        unlimited.setOnAction(e -> breakAction(onBreak, null));
        mb.getItems().addAll(custom, unlimited);
        return mb;
    }

    private void breakAction(boolean onBreak, Duration d) {
        if (onBreak) {
            ctx.session.changeBreak(d);
        } else {
            ctx.session.takeBreak(d);
        }
    }

    private Optional<Integer> askMinutes(String title, String prompt) {
        TextInputDialog d = new TextInputDialog("10");
        d.initOwner(root.getScene().getWindow());
        d.setTitle(title);
        d.setHeaderText(title);
        d.setContentText(prompt);
        app.flowcue.app.ui.Theme.styleDialog(d.getDialogPane());
        return d.showAndWait().flatMap(v -> {
            try {
                int m = Integer.parseInt(v.strip());
                return m >= 1 && m <= 240 ? Optional.of(m) : Optional.empty();
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
        });
    }

    private void renderPresets() {
        presets.getChildren().clear();
        if (ctx.session.stateProperty().get() != FocusState.OFF) {
            return;
        }
        FocusProfile base = ctx.session.activeProfileProperty().get();
        if (base == null) {
            return;
        }
        presets.getChildren().add(Ui.label("Quick start:", "caption"));
        presets.getChildren().add(preset("Open-ended", base, SessionMode.OPEN_ENDED, base.focusMinutes()));
        presets.getChildren().add(preset("25 min", base, SessionMode.COUNTDOWN, 25));
        presets.getChildren().add(preset("50 min", base, SessionMode.COUNTDOWN, 50));
        presets.getChildren().add(preset("90 min", base, SessionMode.COUNTDOWN, 90));
        presets.getChildren().add(preset("Pomodoro", base, SessionMode.POMODORO, ctx.settings().pomodoroFocus));
    }

    private Button preset(String label, FocusProfile base, SessionMode mode, int minutes) {
        return Ui.button(label, () -> {
            FocusProfile p = new FocusProfile(base.id(), base.name(), base.musicProvider(), base.playlistUri(),
                    base.playback(), mode, minutes,
                    mode == SessionMode.POMODORO ? ctx.settings().pomodoroShortBreak : base.breakMinutes(),
                    base.breakMusic(), base.restriction(), base.projectId(), base.autoResume(), base.isDefault(),
                    base.builtIn());
            start(p);
        }, "ghost", "chip");
    }

    private void renderRestriction() {
        boolean on = ctx.distractions.activeProperty().get();
        FocusState st = ctx.session.stateProperty().get();
        if (st == FocusState.FOCUS && on) {
            restriction.setText(ctx.session.sessionRestriction() + " is active.");
            Button pause = Ui.button("Pause restrictions (15 min)",
                    () -> ctx.distractions.pauseFor(Duration.ofMinutes(15)), "ghost", "chip");
            restriction.setGraphic(pause);
            restriction.setContentDisplay(javafx.scene.control.ContentDisplay.RIGHT);
        } else if (st == FocusState.BREAK) {
            restriction.setGraphic(null);
            restriction.setText("Restrictions are lifted during breaks.");
        } else {
            restriction.setGraphic(null);
            restriction.setText("");
        }
    }

    // ------------------------------------------------------------------ actions

    private void lockIn() {
        start(ctx.session.activeProfileProperty().get());
    }

    private void start(FocusProfile p) {
        TaskItem task = taskBox.getValue();
        Long taskId = task == null ? null : task.id();
        Long projectId = task == null ? null : task.projectId();
        String intention = null;
        if (ctx.settings().intentionPrompt) {
            Optional<Intention> in = askIntention();
            if (in.isEmpty()) {
                return; // cancelled
            }
            intention = in.get().text();
            if (in.get().task() != null) {
                taskId = in.get().task().id();
                projectId = in.get().task().projectId();
                taskBox.setValue(in.get().task());
            }
        }
        ctx.session.lockIn(p, intention, taskId, projectId);
    }

    private record Intention(String text, TaskItem task) {
    }

    private Optional<Intention> askIntention() {
        Dialog<Intention> d = new Dialog<>();
        d.initOwner(root.getScene().getWindow());
        d.setTitle("What are you working on?");
        d.setHeaderText("What are you working on?");
        TextField text = new TextField();
        text.setPromptText("A short intention (optional)");
        ComboBox<TaskItem> task = new ComboBox<>();
        task.getItems().setAll(taskBox.getItems());
        task.setValue(taskBox.getValue());
        task.setPromptText("Or pick a task (optional)");
        task.setMaxWidth(Double.MAX_VALUE);
        d.getDialogPane().setContent(new VBox(10, text, task));
        ButtonType go = new ButtonType("Lock In", javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
        ButtonType skip = new ButtonType("Skip", javafx.scene.control.ButtonBar.ButtonData.OTHER);
        d.getDialogPane().getButtonTypes().addAll(go, skip, ButtonType.CANCEL);
        app.flowcue.app.ui.Theme.styleDialog(d.getDialogPane());
        d.setResultConverter(bt -> {
            if (bt == go) {
                return new Intention(text.getText(), task.getValue());
            }
            if (bt == skip) {
                return new Intention(null, null);
            }
            return null;
        });
        javafx.application.Platform.runLater(text::requestFocus);
        return d.showAndWait();
    }

    private void showSummary(SessionSummary summary) {
        SessionRecord r = summary.record();
        Dialog<Void> d = new Dialog<>();
        Optional<javafx.stage.Window> owner = javafx.stage.Window.getWindows().stream()
                .filter(w -> w instanceof javafx.stage.Stage st && st.isShowing() && st.getTitle() != null
                        && st.getTitle().startsWith("FlowCue") && st.getOwner() == null && st.getScene() != null
                        && st.getScene().getRoot() instanceof javafx.scene.layout.BorderPane)
                .findFirst();
        if (owner.isPresent()) {
            d.initOwner(owner.get());
        } else {
            ctx.session.lastSummaryProperty().set(null);
            return; // window hidden in the tray: don't pop dialogs; history has the record
        }
        d.setTitle("Session complete");
        d.setHeaderText(switch (r.status()) {
            case COMPLETED -> "Nice work.";
            case ENDED_EARLY -> "Session saved.";
            case INTERRUPTED -> "Session saved.";
        });
        VBox body = new VBox(8);
        body.getChildren().add(Ui.label("Focus: " + Durations.human(summary.focus()), "h2"));
        body.getChildren().add(Ui.label("Breaks: " + Durations.human(summary.breaks()) + " (" + r.breakCount() + ")", "muted"));
        if (r.intention() != null) {
            body.getChildren().add(Ui.label("Intention: " + r.intention(), "muted"));
        }
        Label assoc = Ui.label("", "muted");
        body.getChildren().add(assoc);
        body.getChildren().add(Ui.label("Status: " + switch (r.status()) {
            case COMPLETED -> "completed";
            case ENDED_EARLY -> "ended before the timer finished";
            case INTERRUPTED -> "interrupted";
        }, "caption"));
        Ui.then(ctx.async(() -> {
            String t = r.taskId() == null ? null : ctx.store.tasks.find(r.taskId()).map(TaskItem::title).orElse(null);
            String p = r.projectId() == null ? null : ctx.store.projects.find(r.projectId()).map(Project::name).orElse(null);
            return (t == null ? "" : "Task: " + t + "   ") + (p == null ? "" : "Project: " + p);
        }), assoc::setText, e -> { });
        d.getDialogPane().setContent(body);
        d.getDialogPane().setMinWidth(380);
        d.getDialogPane().getButtonTypes().add(new ButtonType("Done", javafx.scene.control.ButtonBar.ButtonData.OK_DONE));
        app.flowcue.app.ui.Theme.styleDialog(d.getDialogPane());
        d.show();
        d.setOnHidden(e -> ctx.session.lastSummaryProperty().set(null));
    }
}
