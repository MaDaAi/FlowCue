package app.flowcue.persistence;

import app.flowcue.core.model.TaskItem;
import app.flowcue.core.model.TaskPriority;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class TaskRepository {
    private static final String SELECT = "SELECT t.*, (SELECT COALESCE(SUM(s.focus_ms), 0) FROM focus_session s "
            + "WHERE s.task_id = t.id) AS spent FROM task t ";

    private final Database db;

    public TaskRepository(Database db) {
        this.db = db;
    }

    public TaskItem save(TaskItem t) {
        long id = db.tx(c -> {
            if (t.id() <= 0) {
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO task (title, notes, priority, due_date, estimate_minutes, project_id, completed, "
                                + "completed_at, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    bind(ps, t);
                    ps.setLong(9, (t.createdAt() == null ? Instant.now() : t.createdAt()).toEpochMilli());
                    ps.executeUpdate();
                    return Rows.generatedId(ps);
                }
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE task SET title = ?, notes = ?, priority = ?, due_date = ?, estimate_minutes = ?, "
                            + "project_id = ?, completed = ?, completed_at = ? WHERE id = ?")) {
                bind(ps, t);
                ps.setLong(9, t.id());
                ps.executeUpdate();
                return t.id();
            }
        });
        return find(id).orElseThrow();
    }

    private static void bind(PreparedStatement ps, TaskItem t) throws SQLException {
        ps.setString(1, t.title());
        Rows.setString(ps, 2, t.notes());
        ps.setString(3, t.priority().name());
        Rows.setString(ps, 4, t.dueDate() == null ? null : t.dueDate().toString());
        Rows.setInt(ps, 5, t.estimateMinutes());
        Rows.setLong(ps, 6, t.projectId());
        ps.setInt(7, t.completed() ? 1 : 0);
        Rows.setInstant(ps, 8, t.completedAt());
    }

    public Optional<TaskItem> find(long id) {
        return db.read(c -> {
            try (PreparedStatement ps = c.prepareStatement(SELECT + "WHERE t.id = ?")) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(map(rs)) : Optional.empty();
                }
            }
        });
    }

    public List<TaskItem> all(boolean includeCompleted) {
        return db.read(c -> {
            try (PreparedStatement ps = c.prepareStatement(SELECT + (includeCompleted ? "" : "WHERE t.completed = 0 ")
                    + "ORDER BY t.completed, CASE t.priority WHEN 'HIGH' THEN 0 WHEN 'NORMAL' THEN 1 ELSE 2 END, "
                    + "t.due_date IS NULL, t.due_date, t.created_at")) {
                List<TaskItem> out = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        out.add(map(rs));
                    }
                }
                return out;
            }
        });
    }

    public List<TaskItem> forProject(long projectId) {
        return all(true).stream().filter(t -> t.projectId() != null && t.projectId() == projectId).toList();
    }

    public boolean delete(long id) {
        return db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM task WHERE id = ?")) {
                ps.setLong(1, id);
                return ps.executeUpdate() > 0;
            }
        });
    }

    static TaskItem map(ResultSet rs) throws SQLException {
        String due = rs.getString("due_date");
        return new TaskItem(rs.getLong("id"), rs.getString("title"), rs.getString("notes"),
                Rows.enumOr(TaskPriority.class, rs.getString("priority"), TaskPriority.NORMAL),
                due == null ? null : LocalDate.parse(due), Rows.getInt(rs, "estimate_minutes"),
                Rows.getLong(rs, "project_id"), rs.getInt("completed") != 0, Rows.getInstant(rs, "created_at"),
                Rows.getInstant(rs, "completed_at"), rs.getLong("spent"));
    }
}
