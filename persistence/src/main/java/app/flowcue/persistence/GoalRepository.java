package app.flowcue.persistence;

import app.flowcue.core.model.FocusGoal;
import app.flowcue.core.model.GoalType;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public final class GoalRepository {
    private final Database db;

    public GoalRepository(Database db) {
        this.db = db;
    }

    public FocusGoal save(FocusGoal g) {
        long id = db.tx(c -> {
            if (g.id() <= 0) {
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO focus_goal (type, target, project_id, enabled) VALUES (?, ?, ?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    bind(ps, g);
                    ps.executeUpdate();
                    return Rows.generatedId(ps);
                }
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE focus_goal SET type = ?, target = ?, project_id = ?, enabled = ? WHERE id = ?")) {
                bind(ps, g);
                ps.setLong(5, g.id());
                ps.executeUpdate();
                return g.id();
            }
        });
        return new FocusGoal(id, g.type(), g.target(), g.projectId(), g.enabled());
    }

    private static void bind(PreparedStatement ps, FocusGoal g) throws SQLException {
        ps.setString(1, g.type().name());
        ps.setInt(2, g.target());
        Rows.setLong(ps, 3, g.projectId());
        ps.setInt(4, g.enabled() ? 1 : 0);
    }

    public List<FocusGoal> all() {
        return db.read(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM focus_goal ORDER BY id")) {
                List<FocusGoal> out = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        GoalType type = Rows.enumOr(GoalType.class, rs.getString("type"), null);
                        if (type == null) {
                            continue;
                        }
                        out.add(new FocusGoal(rs.getLong("id"), type, rs.getInt("target"), Rows.getLong(rs, "project_id"),
                                rs.getInt("enabled") != 0));
                    }
                }
                return out;
            }
        });
    }

    public boolean delete(long id) {
        return db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM focus_goal WHERE id = ?")) {
                ps.setLong(1, id);
                return ps.executeUpdate() > 0;
            }
        });
    }
}
