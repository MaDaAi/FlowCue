package app.flowcue.app.ui.views;

import app.flowcue.app.AppContext;
import app.flowcue.app.ui.Forms;
import app.flowcue.app.ui.Ui;
import app.flowcue.app.ui.View;
import app.flowcue.core.model.Project;
import app.flowcue.core.model.TaskItem;
import app.flowcue.core.model.TaskPriority;
import app.flowcue.core.util.Durations;
import javafx.beans.property.SimpleStringProperty;
import javafx.scene.Node;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public final class TasksView implements View {
    private final AppContext ctx;
    private final VBox root = new VBox(16);
    private final TableView<TaskItem> table = new TableView<>();
    private final CheckBox showDone = new CheckBox("Show completed");
    private final TextField quickAdd = new TextField();
    private Map<Long, String> projectNames = Map.of();
    private List<Project> projects = List.of();

    public TasksView(AppContext ctx) {
        this.ctx = ctx;
        build();
    }

    @Override
    public String title() {
        return "Tasks";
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
        quickAdd.setPromptText("Add a task and press Enter");
        quickAdd.setAccessibleText("New task title");
        quickAdd.setOnAction(e -> {
            String t = quickAdd.getText();
            if (t != null && !t.isBlank()) {
                save(new TaskItem(0, t, null, TaskPriority.NORMAL, null, null, null, false, null, null, 0));
                quickAdd.clear();
            }
        });
        quickAdd.setPrefColumnCount(40);
        showDone.setOnAction(e -> reload());

        TableColumn<TaskItem, String> title = col("Task", t -> (t.completed() ? "\u2713 " : "") + t.title(), 280);
        TableColumn<TaskItem, String> prio = col("Priority", t -> t.priority().toString(), 90);
        TableColumn<TaskItem, String> due = col("Due", t -> t.dueDate() == null ? "" : t.dueDate().toString(), 110);
        TableColumn<TaskItem, String> proj = col("Project", t -> t.projectId() == null ? "" : projectNames.getOrDefault(t.projectId(), ""), 150);
        TableColumn<TaskItem, String> est = col("Estimate", t -> t.estimateMinutes() == null ? "" : t.estimateMinutes() + "m", 80);
        TableColumn<TaskItem, String> spent = col("Focused", t -> Durations.humanMillis(t.focusMillis()), 90);
        table.getColumns().setAll(List.of(title, prio, due, proj, est, spent));
        table.setPlaceholder(new Label("No tasks yet. Tasks are optional: you can focus without one."));
        table.setPrefHeight(440);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setRowFactory(tv -> {
            var row = new javafx.scene.control.TableRow<TaskItem>();
            row.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && !row.isEmpty()) {
                    edit(row.getItem());
                }
            });
            return row;
        });

        var actions = Ui.row(8,
                Ui.button("New task", () -> edit(null), "primary"),
                Ui.button("Edit", () -> selected(this::edit), "ghost"),
                Ui.button("Mark done / not done", () -> selected(t -> save(t.withCompleted(!t.completed(), Instant.now()))), "ghost"),
                Ui.button("Delete", () -> selected(this::delete), "ghost", "danger"),
                Ui.spacer(), showDone);

        root.getChildren().addAll(Ui.label("Tasks", "h1"),
                Ui.label("A light list of what you're working on. Pick a task on the Focus screen to track time against it.", "muted"),
                quickAdd, actions, table);
    }

    private static TableColumn<TaskItem, String> col(String name, java.util.function.Function<TaskItem, String> f, double w) {
        TableColumn<TaskItem, String> c = new TableColumn<>(name);
        c.setCellValueFactory(cd -> new SimpleStringProperty(f.apply(cd.getValue())));
        c.setPrefWidth(w);
        return c;
    }

    private void selected(java.util.function.Consumer<TaskItem> c) {
        TaskItem t = table.getSelectionModel().getSelectedItem();
        if (t != null) {
            c.accept(t);
        }
    }

    private void reload() {
        boolean all = showDone.isSelected();
        Ui.then(ctx.async(() -> new Object[]{ctx.store.tasks.all(all), ctx.store.projects.all(true)}), d -> {
            @SuppressWarnings("unchecked") List<TaskItem> tasks = (List<TaskItem>) d[0];
            @SuppressWarnings("unchecked") List<Project> ps = (List<Project>) d[1];
            projects = ps;
            projectNames = ps.stream().collect(Collectors.toMap(Project::id, Project::name));
            table.getItems().setAll(tasks);
        }, err -> Ui.error(root.getScene().getWindow(), "Couldn't load tasks", err));
    }

    private void save(TaskItem t) {
        Ui.then(ctx.async(() -> ctx.store.tasks.save(t)), x -> reload(),
                err -> Ui.error(root.getScene().getWindow(), "Couldn't save the task", err));
    }

    private void delete(TaskItem t) {
        if (Ui.confirm(root.getScene().getWindow(), "Delete \"" + t.title() + "\"?",
                "The task is removed. Sessions you focused on it stay in your history, without the task name.", "Delete")) {
            Ui.then(ctx.async(() -> ctx.store.tasks.delete(t.id())), x -> reload(),
                    err -> Ui.error(root.getScene().getWindow(), "Couldn't delete", err));
        }
    }

    private void edit(TaskItem existing) {
        TextField title = new TextField(existing == null ? "" : existing.title());
        TextArea notes = new TextArea(existing == null || existing.notes() == null ? "" : existing.notes());
        notes.setPrefRowCount(3);
        ComboBox<TaskPriority> prio = new ComboBox<>();
        prio.getItems().setAll(TaskPriority.values());
        prio.setValue(existing == null ? TaskPriority.NORMAL : existing.priority());
        DatePicker due = new DatePicker(existing == null ? null : existing.dueDate());
        Spinner<Integer> est = new Spinner<>(0, 6000, existing == null || existing.estimateMinutes() == null ? 0 : existing.estimateMinutes(), 15);
        est.setEditable(true);
        ComboBox<Project> proj = new ComboBox<>();
        proj.getItems().add(null);
        proj.getItems().addAll(projects.stream().filter(p -> !p.archived()).toList());
        proj.setPromptText("No project");
        if (existing != null && existing.projectId() != null) {
            projects.stream().filter(p -> p.id() == existing.projectId()).findFirst().ifPresent(proj::setValue);
        }
        new Forms().add("Title", title).add("Notes", notes).add("Priority", prio).add("Due date", due)
                .add("Estimate (minutes)", est).add("Project", proj)
                .show(root.getScene().getWindow(), existing == null ? "New task" : "Edit task", "Save", () -> new TaskItem(
                        existing == null ? 0 : existing.id(), title.getText(), notes.getText(), prio.getValue(), due.getValue(),
                        est.getValue() == null || est.getValue() == 0 ? null : est.getValue(),
                        proj.getValue() == null ? null : proj.getValue().id(),
                        existing != null && existing.completed(), existing == null ? null : existing.createdAt(),
                        existing == null ? null : existing.completedAt(), 0))
                .ifPresent(this::save);
    }
}
