package app.flowcue.app.ui.views;

import app.flowcue.app.AppContext;
import app.flowcue.app.ui.Forms;
import app.flowcue.app.ui.Ui;
import app.flowcue.app.ui.View;
import app.flowcue.core.focus.SessionRecord;
import app.flowcue.core.model.Project;
import app.flowcue.core.model.TaskItem;
import app.flowcue.core.util.Durations;
import javafx.scene.Node;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ProjectsView implements View {
    private final AppContext ctx;
    private final VBox root = new VBox(16);
    private final ListView<Project> list = new ListView<>();
    private final CheckBox showArchived = new CheckBox("Show archived");
    private Map<Long, long[]> stats = new HashMap<>(); // projectId -> {focusMs, tasks, done}

    public ProjectsView(AppContext ctx) {
        this.ctx = ctx;
        build();
    }

    @Override
    public String title() {
        return "Projects";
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
        list.setPrefHeight(420);
        list.setPlaceholder(Ui.label("No projects yet. Projects are optional groupings like \"Linear Algebra\" or \"Work\".", "muted"));
        list.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(Project p, boolean empty) {
                super.updateItem(p, empty);
                if (empty || p == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                long[] s = stats.getOrDefault(p.id(), new long[3]);
                Circle dot = new Circle(6, p.color() == null ? Color.GRAY : Color.web(p.color()));
                VBox text = new VBox(2, Ui.label(p.name() + (p.archived() ? " (archived)" : ""), "h3"),
                        Ui.label(Durations.humanMillis(s[0]) + " focused \u00B7 " + s[2] + "/" + s[1] + " tasks done"
                                + (p.description() == null ? "" : " \u00B7 " + p.description()), "caption"));
                HBox row = Ui.row(12, dot, text);
                setGraphic(row);
                setText(null);
                setAccessibleText(p.name());
            }
        });
        list.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2 && list.getSelectionModel().getSelectedItem() != null) {
                edit(list.getSelectionModel().getSelectedItem());
            }
        });
        showArchived.setOnAction(e -> reload());
        root.getChildren().addAll(Ui.label("Projects", "h1"),
                Ui.label("Group tasks and sessions. Everything works without projects.", "muted"),
                Ui.row(8, Ui.button("New project", () -> edit(null), "primary"),
                        Ui.button("Edit", () -> sel(this::edit), "ghost"),
                        Ui.button("Archive / restore", () -> sel(p -> save(new Project(p.id(), p.name(), p.color(),
                                p.description(), !p.archived(), p.createdAt()))), "ghost"),
                        Ui.button("Delete", () -> sel(this::delete), "ghost", "danger"), Ui.spacer(), showArchived),
                list);
    }

    private void sel(java.util.function.Consumer<Project> c) {
        Project p = list.getSelectionModel().getSelectedItem();
        if (p != null) {
            c.accept(p);
        }
    }

    private void reload() {
        boolean archived = showArchived.isSelected();
        Ui.then(ctx.async(() -> {
            List<Project> ps = ctx.store.projects.all(archived);
            Map<Long, long[]> st = new HashMap<>();
            for (SessionRecord s : ctx.store.sessions.all()) {
                if (s.projectId() != null) {
                    st.computeIfAbsent(s.projectId(), k -> new long[3])[0] += s.focusMillis();
                }
            }
            for (TaskItem t : ctx.store.tasks.all(true)) {
                if (t.projectId() != null) {
                    long[] a = st.computeIfAbsent(t.projectId(), k -> new long[3]);
                    a[1]++;
                    if (t.completed()) {
                        a[2]++;
                    }
                }
            }
            stats = st;
            return ps;
        }), list.getItems()::setAll, err -> Ui.error(root.getScene().getWindow(), "Couldn't load projects", err));
    }

    private void save(Project p) {
        Ui.then(ctx.async(() -> ctx.store.projects.save(p)), x -> reload(),
                err -> Ui.error(root.getScene().getWindow(), "Couldn't save", err));
    }

    private void delete(Project p) {
        if (Ui.confirm(root.getScene().getWindow(), "Delete project \"" + p.name() + "\"?",
                "The project is removed. Its tasks and focus sessions are kept but will no longer belong to a project. "
                        + "Archive it instead if you only want to hide it.", "Delete")) {
            Ui.then(ctx.async(() -> ctx.store.projects.delete(p.id())), x -> reload(),
                    err -> Ui.error(root.getScene().getWindow(), "Couldn't delete", err));
        }
    }

    private void edit(Project existing) {
        TextField name = new TextField(existing == null ? "" : existing.name());
        ColorPicker color = new ColorPicker(existing == null || existing.color() == null ? Color.web("#A7E8BC") : Color.web(existing.color()));
        TextArea desc = new TextArea(existing == null || existing.description() == null ? "" : existing.description());
        desc.setPrefRowCount(3);
        new Forms().add("Name", name).add("Color", color).add("Description", desc)
                .show(root.getScene().getWindow(), existing == null ? "New project" : "Edit project", "Save", () ->
                        new Project(existing == null ? 0 : existing.id(), name.getText(), hex(color.getValue()),
                                desc.getText(), existing != null && existing.archived(), existing == null ? null : existing.createdAt()))
                .ifPresent(this::save);
    }

    static String hex(Color c) {
        return String.format("#%02X%02X%02X", (int) Math.round(c.getRed() * 255), (int) Math.round(c.getGreen() * 255),
                (int) Math.round(c.getBlue() * 255));
    }
}
