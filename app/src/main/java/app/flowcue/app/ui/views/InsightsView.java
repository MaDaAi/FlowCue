package app.flowcue.app.ui.views;

import app.flowcue.analytics.Insights;
import app.flowcue.analytics.InsightsService;
import app.flowcue.app.AppContext;
import app.flowcue.app.ui.Forms;
import app.flowcue.app.ui.Ui;
import app.flowcue.app.ui.View;
import app.flowcue.core.model.FocusGoal;
import app.flowcue.core.model.GoalType;
import app.flowcue.core.model.Project;
import app.flowcue.core.python.PythonRunner;
import app.flowcue.core.util.Durations;
import javafx.scene.Node;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.Spinner;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;

/** Insights from stored sessions only. Figures are recorded time, not a measure of attention. */
public final class InsightsView implements View {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d");
    private static final DateTimeFormatter WEEK = DateTimeFormatter.ofPattern("d MMM");

    private final AppContext ctx;
    private final VBox root = new VBox(18);
    private final ComboBox<String> range = new ComboBox<>();
    private final DatePicker from = new DatePicker();
    private final DatePicker to = new DatePicker();
    private final Label total = new Label("-");
    private final Label breaks = new Label("-");
    private final Label sessions = new Label("-");
    private final Label avg = new Label("-");
    private final Label longest = new Label("-");
    private final Label completion = new Label("-");
    private final BarChart<String, Number> bars = new BarChart<>(new CategoryAxis(), new NumberAxis());
    private final PieChart projects = new PieChart();
    private final PieChart focusVsBreak = new PieChart();
    private final VBox taskList = new VBox(6);
    private final VBox profileList = new VBox(6);
    private final GridPane heat = new GridPane();
    private final VBox goals = new VBox(10);
    private final Label pyStatus = Ui.label("", "caption");

    public InsightsView(AppContext ctx) {
        this.ctx = ctx;
        build();
    }

    @Override
    public String title() {
        return "Insights";
    }

    @Override
    public Node node() {
        return Ui.page(root);
    }

    @Override
    public void onShow() {
        reload();
    }

    private void build() {
        range.getItems().setAll("This week", "Last 7 days", "Last 30 days", "This month", "This year", "Custom");
        range.setValue("This week");
        range.setOnAction(e -> {
            boolean custom = "Custom".equals(range.getValue());
            from.setDisable(!custom);
            to.setDisable(!custom);
            reload();
        });
        from.setDisable(true);
        to.setDisable(true);
        from.setOnAction(e -> reload());
        to.setOnAction(e -> reload());
        from.setPromptText("From");
        to.setPromptText("To");

        HBox tiles1 = new HBox(12, Ui.stat("Focus time", total), Ui.stat("Break time", breaks), Ui.stat("Sessions", sessions));
        HBox tiles2 = new HBox(12, Ui.stat("Average session", avg), Ui.stat("Longest session", longest),
                Ui.stat("Completed", completion));

        bars.setLegendVisible(false);
        bars.setAnimated(false);
        bars.setPrefHeight(260);
        bars.getYAxis().setLabel("Minutes");
        projects.setAnimated(false);
        projects.setLegendVisible(false);
        projects.setPrefHeight(260);
        focusVsBreak.setAnimated(false);
        focusVsBreak.setLegendVisible(false);
        focusVsBreak.setPrefHeight(260);
        VBox projCard = Ui.card(Ui.label("By project", "h3"), projects);
        VBox fbCard = Ui.card(Ui.label("Focus vs breaks", "h3"), focusVsBreak);
        HBox.setHgrow(projCard, Priority.ALWAYS);
        HBox.setHgrow(fbCard, Priority.ALWAYS);
        VBox tasksCard = Ui.card(Ui.label("By task", "h3"), taskList);
        VBox profilesCard = Ui.card(Ui.label("By profile", "h3"), profileList);
        HBox.setHgrow(tasksCard, Priority.ALWAYS);
        HBox.setHgrow(profilesCard, Priority.ALWAYS);

        heat.setHgap(3);
        heat.setVgap(3);

        boolean py = ctx.python().isPresent();
        var report = Ui.button("Create HTML report...", this::pythonReport, "ghost");
        report.setDisable(!py);
        pyStatus.setText(py ? "Uses the optional Python report tool." : "Reports need Python 3.12+ (optional).");

        root.getChildren().addAll(Ui.label("Insights", "h1"),
                Ui.label("Based on the sessions you recorded. FlowCue measures session time, not concentration.", "muted"),
                Ui.row(8, range, from, to, Ui.spacer(), report), pyStatus, tiles1, tiles2,
                Ui.card(Ui.label("Focus over time", "h3"), bars), new HBox(12, projCard, fbCard),
                new HBox(12, tasksCard, profilesCard),
                Ui.card(Ui.label("Last 12 months", "h3"), heat, Ui.label("Each square is a day; darker means more focus time.", "caption")),
                goalsCard());
    }

    private LocalDate[] currentRange() {
        LocalDate today = LocalDate.now(ctx.zone);
        return switch (range.getValue()) {
            case "Last 7 days" -> new LocalDate[]{today.minusDays(6), today.plusDays(1)};
            case "Last 30 days" -> new LocalDate[]{today.minusDays(29), today.plusDays(1)};
            case "This month" -> new LocalDate[]{today.withDayOfMonth(1), today.withDayOfMonth(1).plusMonths(1)};
            case "This year" -> new LocalDate[]{today.withDayOfYear(1), today.withDayOfYear(1).plusYears(1)};
            case "Custom" -> {
                LocalDate a = from.getValue() == null ? today.minusDays(6) : from.getValue();
                LocalDate b = to.getValue() == null ? today : to.getValue();
                if (b.isBefore(a)) {
                    LocalDate t = a;
                    a = b;
                    b = t;
                }
                if (a.plusYears(5).isBefore(b)) {
                    a = b.minusYears(5);
                }
                yield new LocalDate[]{a, b.plusDays(1)};
            }
            default -> {
                LocalDate mon = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                yield new LocalDate[]{mon, mon.plusDays(7)};
            }
        };
    }

    private record Data(Insights insights, Map<LocalDate, Long> heat, List<InsightsService.GoalProgress> goals) {
    }

    private void reload() {
        LocalDate[] r = currentRange();
        LocalDate today = LocalDate.now(ctx.zone);
        Ui.then(ctx.async(() -> new Data(ctx.insights.between(r[0], r[1]), ctx.insights.heatmap(today),
                ctx.insights.goalProgress(today))), this::render,
                err -> Ui.error(root.getScene().getWindow(), "Couldn't load insights", err));
    }

    private void render(Data d) {
        Insights i = d.insights();
        total.setText(Durations.humanMillis(i.totalFocusMillis()));
        breaks.setText(Durations.humanMillis(i.totalBreakMillis()));
        sessions.setText(String.valueOf(i.sessions()));
        avg.setText(i.sessions() == 0 ? "-" : Durations.humanMillis(i.averageSessionMillis()));
        longest.setText(i.sessions() == 0 ? "-" : Durations.humanMillis(i.longestSessionMillis()));
        completion.setText(i.sessions() == 0 ? "-" : Math.round(i.completionRate() * 100) + "%");

        XYChart.Series<String, Number> series = new XYChart.Series<>();
        boolean daily = i.focusByDay().size() <= 35;
        if (daily) {
            i.focusByDay().forEach((day, ms) -> series.getData().add(new XYChart.Data<>(DAY.format(day), ms / 60_000.0)));
        } else if (i.focusByDay().size() <= 190) {
            i.focusByWeek().forEach((wk, ms) -> series.getData().add(new XYChart.Data<>(WEEK.format(wk), ms / 60_000.0)));
        } else {
            i.focusByMonth().forEach((m, ms) -> series.getData().add(new XYChart.Data<>(m, ms / 60_000.0)));
        }
        bars.getData().setAll(List.of(series));
        for (XYChart.Data<String, Number> pt : series.getData()) {
            if (pt.getNode() != null) {
                Tooltip.install(pt.getNode(), new Tooltip(pt.getXValue() + ": " + Math.round(pt.getYValue().doubleValue()) + " min"));
            }
        }

        projects.getData().clear();
        i.focusByProject().entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(6)
                .forEach(e -> projects.getData().add(new PieChart.Data(e.getKey() + " (" + Durations.humanMillis(e.getValue()) + ")",
                        e.getValue())));
        focusVsBreak.getData().clear();
        if (i.totalFocusMillis() + i.totalBreakMillis() > 0) {
            focusVsBreak.getData().addAll(new PieChart.Data("Focus " + Durations.humanMillis(i.totalFocusMillis()), i.totalFocusMillis()),
                    new PieChart.Data("Breaks " + Durations.humanMillis(i.totalBreakMillis()), i.totalBreakMillis()));
        }
        list(taskList, i.focusByTask(), "No task time in this range.");
        list(profileList, i.focusByProfile(), "No sessions in this range.");
        renderHeat(d.heat());
        renderGoals(d.goals());
    }

    private static void list(VBox box, Map<String, Long> data, String empty) {
        box.getChildren().clear();
        if (data.isEmpty()) {
            box.getChildren().add(Ui.label(empty, "muted"));
            return;
        }
        long max = data.values().stream().mapToLong(Long::longValue).max().orElse(1);
        data.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(8).forEach(e -> {
            ProgressBar pb = new ProgressBar(max == 0 ? 0 : (double) e.getValue() / max);
            pb.setPrefWidth(140);
            pb.setAccessibleText(e.getKey());
            box.getChildren().add(Ui.row(10, Ui.label(e.getKey()), Ui.spacer(), Ui.label(Durations.humanMillis(e.getValue()), "muted"), pb));
        });
    }

    private void renderHeat(Map<LocalDate, Long> data) {
        heat.getChildren().clear();
        if (data.isEmpty()) {
            return;
        }
        long max = Math.max(1, data.values().stream().mapToLong(Long::longValue).max().orElse(1));
        LocalDate start = data.keySet().iterator().next();
        for (Map.Entry<LocalDate, Long> e : data.entrySet()) {
            int col = (int) java.time.temporal.ChronoUnit.WEEKS.between(start, e.getKey());
            int row = e.getKey().getDayOfWeek().getValue() - 1;
            Region cell = new Region();
            cell.setPrefSize(11, 11);
            cell.getStyleClass().add("heat-cell");
            double level = e.getValue() == 0 ? 0 : 0.2 + 0.8 * Math.min(1, (double) e.getValue() / max);
            cell.setStyle(level == 0 ? "-fx-background-color: -fc-elevated;"
                    : String.format(java.util.Locale.ROOT, "-fx-background-color: -fc-accent; -fx-opacity: %.2f;", level));
            Tooltip.install(cell, new Tooltip(e.getKey() + ": " + Durations.humanMillis(e.getValue())));
            heat.add(cell, col, row);
        }
    }

    // ------------------------------------------------------------------ goals

    private Node goalsCard() {
        var add = Ui.button("Add goal", this::addGoal, "ghost");
        var toggle = new javafx.scene.control.CheckBox("Show goals");
        toggle.setSelected(ctx.settings().goalsEnabled);
        toggle.setOnAction(e -> {
            ctx.updateSettings(s -> s.goalsEnabled = toggle.isSelected());
            goals.setVisible(toggle.isSelected());
            goals.setManaged(toggle.isSelected());
        });
        goals.setVisible(ctx.settings().goalsEnabled);
        goals.setManaged(ctx.settings().goalsEnabled);
        return Ui.card(Ui.row(8, Ui.label("Personal goals", "h3"), Ui.spacer(), toggle, add), goals,
                Ui.label("Goals are just a reference. Missing one doesn't reset anything.", "caption"));
    }

    private void renderGoals(List<InsightsService.GoalProgress> list) {
        goals.getChildren().clear();
        if (list.isEmpty()) {
            goals.getChildren().add(Ui.label("No goals set.", "muted"));
        }
        for (InsightsService.GoalProgress g : list) {
            ProgressBar pb = new ProgressBar(g.fraction());
            pb.setMaxWidth(Double.MAX_VALUE);
            pb.setAccessibleText(g.label());
            HBox.setHgrow(pb, Priority.ALWAYS);
            String unit = g.goal().type() == GoalType.DAILY_SESSIONS ? "" : " min";
            var del = Ui.iconButton("\u2715", "Remove goal", () -> Ui.then(ctx.async(() -> ctx.store.goals.delete(g.goal().id())),
                    x -> reload(), err -> { }));
            del.getStyleClass().add("chip");
            goals.getChildren().add(new VBox(4, Ui.row(8, Ui.label(g.label()), Ui.spacer(),
                    Ui.label(g.current() + " / " + g.target() + unit, "muted"), del), pb));
        }
    }

    private void addGoal() {
        ComboBox<GoalType> type = new ComboBox<>();
        type.getItems().setAll(GoalType.values());
        type.setValue(GoalType.DAILY_FOCUS_MINUTES);
        Spinner<Integer> target = new Spinner<>(1, 10_000, 120, 15);
        target.setEditable(true);
        ComboBox<Project> project = new ComboBox<>();
        project.setPromptText("For project goals");
        Ui.then(ctx.async(() -> ctx.store.projects.all(false)), project.getItems()::setAll, e -> { });
        new Forms().add("Goal", type).add("Target (minutes or sessions)", target).add("Project", project)
                .show(root.getScene().getWindow(), "Add goal", "Add", () -> new FocusGoal(0, type.getValue(), target.getValue(),
                        project.getValue() == null ? null : project.getValue().id(), true))
                .ifPresent(g -> Ui.then(ctx.async(() -> ctx.store.goals.save(g)), x -> reload(),
                        err -> Ui.error(root.getScene().getWindow(), "Couldn't add goal", err)));
    }

    // ------------------------------------------------------------------ python report

    private void pythonReport() {
        FileChooser fc = new FileChooser();
        fc.setInitialFileName("flowcue-report.html");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("HTML", "*.html"));
        File f = fc.showSaveDialog(root.getScene().getWindow());
        if (f == null) {
            return;
        }
        LocalDate[] r = currentRange();
        pyStatus.setText("Creating report...");
        Ui.then(ctx.async(() -> {
            PythonRunner py = ctx.python().orElseThrow(() -> new RuntimeException("Python isn't available"));
            var sessions = ctx.store.sessions.findBetween(r[0].atStartOfDay(ctx.zone).toInstant(),
                    r[1].atStartOfDay(ctx.zone).toInstant());
            var payload = ctx.exporter.pythonPayload(sessions, "FlowCue report " + r[0] + " to " + r[1].minusDays(1));
            PythonRunner.Result res = py.run("report", payload, Duration.ofSeconds(30));
            if (!res.ok()) {
                throw new RuntimeException("Report failed: " + res.error());
            }
            try {
                Files.writeString(f.toPath(), res.result().path("html").asText(), StandardCharsets.UTF_8);
            } catch (java.io.IOException ex) {
                throw new RuntimeException("Couldn't write the file");
            }
            return f;
        }), x -> pyStatus.setText("Report saved to " + f), err -> pyStatus.setText(err));
    }
}
