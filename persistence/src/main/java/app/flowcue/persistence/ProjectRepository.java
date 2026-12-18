package app.flowcue.persistence;

import app.flowcue.core.model.Project;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class ProjectRepository {
    private final Database db;

    public ProjectRepository(Database db) {
        this.db = db;
    }

    public Project save(Project p) {
        return db.tx(c -> {
            if (p.id() <= 0) {
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO project (name, color, description, archived, created_at) VALUES (?, ?, ?, ?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    bind(ps, p);
                    ps.setLong(5, (p.createdAt() == null ? Instant.now() : p.createdAt()).toEpochMilli());
                    ps.executeUpdate();
                    return p.withId(Rows.generatedId(ps));
                }
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE project SET name = ?, color = ?, description = ?, archived = ? WHERE id = ?")) {
                bind(ps, p);
                ps.setLong(5, p.id());
                ps.executeUpdate();
                return p;
            }
        });
    }

    private static void bind(PreparedStatement ps, Project p) throws SQLException {
        ps.setString(1, p.name());
        Rows.setString(ps, 2, p.color());
        Rows.setString(ps, 3, p.description());
        ps.setInt(4, p.archived() ? 1 : 0);
    }

    public List<Project> all(boolean includeArchived) {
        return db.read(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT * FROM project " + (includeArchived ? "" : "WHERE archived = 0 ") + "ORDER BY name COLLATE NOCASE")) {
                List<Project> out = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        out.add(map(rs));
                    }
                }
                return out;
            }
        });
    }

    public Optional<Project> find(long id) {
        return db.read(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM project WHERE id = ?")) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(map(rs)) : Optional.empty();
                }
            }
        });
    }

    /** Deletes the project. Tasks and sessions keep existing but lose the association. */
    public boolean delete(long id) {
        return db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM project WHERE id = ?")) {
                ps.setLong(1, id);
                return ps.executeUpdate() > 0;
            }
        });
    }

    static Project map(ResultSet rs) throws SQLException {
        return new Project(rs.getLong("id"), rs.getString("name"), rs.getString("color"), rs.getString("description"),
                rs.getInt("archived") != 0, Rows.getInstant(rs, "created_at"));
    }
}
