package app.flowcue.app.ui.views;

import app.flowcue.app.AppContext;
import app.flowcue.app.ui.Ui;
import app.flowcue.app.ui.View;
import app.flowcue.core.focus.SessionRecord;
import app.flowcue.core.model.Project;
import app.flowcue.core.model.TaskItem;
import app.flowcue.core.util.Durations;
import javafx.beans.property.SimpleStringProperty;
import javafx.scene.Node;
import javafx.scene.control.DatePicker;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public final class HistoryView implements View {
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("EEE d MMM yyyy, HH:mm");
    private final AppContext ctx;
    private final VBox root = new VBox(16);
    private final TableView<SessionRecord> table = new TableView<>();
    private final DatePicker from = new DatePicker();
    private final DatePicker to = new DatePicker();
    private Map<Long, String> projects = Map.of();
    private Map<Long, String> tasks = Map.of();

    public HistoryView(AppContext ctx) {
        this.ctx = ctx;
        build();
    }

    @Override
    public String title() {
        return "History";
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
        from.setPromptText("From");
        to.setPromptText("To");
        from.setValue(LocalDate.now(ctx.zone).minusDays(30));
        to.setValue(LocalDate.now(ctx.zone));
        from.setOnAction(e -> reload());
        to.setOnAction(e -> reload());
        table.getColumns().setAll(List.of(
                col("Started", s -> FMT.format(s.startedAt().atZone(ctx.zone)), 200),
                col("Focus", s -> Durations.humanMillis(s.focusMillis()), 80),
                col("Breaks", s -> Durations.humanMillis(s.breakMillis()) + " (" + s.breakCount() + ")", 90),
                col("Mode", s -> s.mode().label(), 100),
                col("Status", s -> switch (s.status()) {
                    case COMPLETED -> "Completed";
                    case ENDED_EARLY -> "Ended early";
                    case INTERRUPTED -> "Interrupted";
                }, 100),
                col("Project", s -> s.projectId() == null ? "" : projects.getOrDefault(s.projectId(), ""), 120),
                col("Task", s -> s.taskId() == null ? "" : tasks.getOrDefault(s.taskId(), ""), 140),
                col("Intention", s -> s.intention() == null ? "" : s.intention(), 160)));
        table.setPrefHeight(480);
        table.setPlaceholder(Ui.label("No sessions in this range.", "muted"));
        table.getSelectionModel().setSelectionMode(javafx.scene.control.SelectionMode.MULTIPLE);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        ctx.session.lastSummaryProperty().addListener((o, a, s) -> {
            if (s != null && root.getScene() != null) {
                reload();
            }
        });

        root.getChildren().addAll(Ui.label("History", "h1"),
                Ui.row(8, from, to, Ui.spacer(),
                        Ui.button("Export CSV...", () -> export(true), "ghost"),
                        Ui.button("Export all data (JSON)...", () -> export(false), "ghost"),
                        Ui.button("Delete selected", this::deleteSelected, "ghost", "danger")),
                table);
    }

    private static TableColumn<SessionRecord, String> col(String n, java.util.function.Function<SessionRecord, String> f, double w) {
        TableColumn<SessionRecord, String> c = new TableColumn<>(n);
        c.setCellValueFactory(cd -> new SimpleStringProperty(f.apply(cd.getValue())));
        c.setPrefWidth(w);
        return c;
    }

    private void reload() {
        LocalDate a = from.getValue() == null ? LocalDate.of(2000, 1, 1) : from.getValue();
        LocalDate b = (to.getValue() == null ? LocalDate.now(ctx.zone) : to.getValue()).plusDays(1);
        Ui.then(ctx.async(() -> {
            projects = ctx.store.projects.all(true).stream().collect(Collectors.toMap(Project::id, Project::name));
            tasks = ctx.store.tasks.all(true).stream().collect(Collectors.toMap(TaskItem::id, TaskItem::title));
            return ctx.store.sessions.findBetween(a.atStartOfDay(ctx.zone).toInstant(), b.atStartOfDay(ctx.zone).toInstant());
        }), table.getItems()::setAll, err -> Ui.error(root.getScene().getWindow(), "Couldn't load history", err));
    }

    private void deleteSelected() {
        List<SessionRecord> sel = List.copyOf(table.getSelectionModel().getSelectedItems());
        if (sel.isEmpty()) {
            return;
        }
        if (Ui.confirm(root.getScene().getWindow(), "Delete " + sel.size() + " session(s)?",
                "The selected sessions and their breaks are permanently removed from this computer and from your "
                        + "insights. This can't be undone.", "Delete")) {
            Ui.then(ctx.async(() -> {
                sel.forEach(s -> ctx.store.sessions.delete(s.id()));
                return true;
            }), x -> {
                reload();
                ctx.session.refreshToday();
            }, err -> Ui.error(root.getScene().getWindow(), "Couldn't delete", err));
        }
    }

    private void export(boolean csv) {
        FileChooser fc = new FileChooser();
        fc.setInitialFileName(csv ? "flowcue-sessions.csv" : "flowcue-export.json");
        fc.getExtensionFilters().add(csv ? new FileChooser.ExtensionFilter("CSV", "*.csv")
                : new FileChooser.ExtensionFilter("JSON", "*.json"));
        File f = fc.showSaveDialog(root.getScene().getWindow());
        if (f == null) {
            return;
        }
        Ui.then(ctx.async(() -> {
            try {
                if (csv) {
                    ctx.exporter.exportSessionsCsv(f.toPath());
                } else {
                    ctx.exporter.exportAllJson(f.toPath());
                }
                return f;
            } catch (java.io.IOException ex) {
                throw new RuntimeException("Couldn't write " + f.getName());
            }
        }), x -> Ui.info(root.getScene().getWindow(), "Export complete", "Saved to " + f),
                err -> Ui.error(root.getScene().getWindow(), "Export failed", err));
    }
}
