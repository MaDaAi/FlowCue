package app.flowcue.persistence;

import app.flowcue.core.model.DistractionRule;
import app.flowcue.core.model.RuleKind;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public final class RuleRepository {
    private final Database db;

    public RuleRepository(Database db) {
        this.db = db;
    }

    public DistractionRule save(DistractionRule r) {
        long id = db.tx(c -> {
            if (r.id() <= 0) {
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO distraction_rule (kind, pattern, label, allow, enabled, profile_id) VALUES (?, ?, ?, ?, ?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    bind(ps, r);
                    ps.executeUpdate();
                    return Rows.generatedId(ps);
                }
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE distraction_rule SET kind = ?, pattern = ?, label = ?, allow = ?, enabled = ?, profile_id = ? WHERE id = ?")) {
                bind(ps, r);
                ps.setLong(7, r.id());
                ps.executeUpdate();
                return r.id();
            }
        });
        return new DistractionRule(id, r.kind(), r.pattern(), r.label(), r.allow(), r.enabled(), r.profileId());
    }

    private static void bind(PreparedStatement ps, DistractionRule r) throws SQLException {
        ps.setString(1, r.kind().name());
        ps.setString(2, r.pattern());
        Rows.setString(ps, 3, r.label());
        ps.setInt(4, r.allow() ? 1 : 0);
        ps.setInt(5, r.enabled() ? 1 : 0);
        Rows.setLong(ps, 6, r.profileId());
    }

    public List<DistractionRule> all() {
        return db.read(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM distraction_rule ORDER BY allow, kind, pattern")) {
                List<DistractionRule> out = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        out.add(new DistractionRule(rs.getLong("id"),
                                Rows.enumOr(RuleKind.class, rs.getString("kind"), RuleKind.APP), rs.getString("pattern"),
                                rs.getString("label"), rs.getInt("allow") != 0, rs.getInt("enabled") != 0,
                                Rows.getLong(rs, "profile_id")));
                    }
                }
                return out;
            }
        });
    }

    public boolean delete(long id) {
        return db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM distraction_rule WHERE id = ?")) {
                ps.setLong(1, id);
                return ps.executeUpdate() > 0;
            }
        });
    }

    /** Replaces all rules in one transaction (used by import). */
    public void replaceAll(List<DistractionRule> rules) {
        db.tx(c -> {
            try (Statement st = c.createStatement()) {
                st.executeUpdate("DELETE FROM distraction_rule");
            }
            for (DistractionRule r : rules) {
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO distraction_rule (kind, pattern, label, allow, enabled, profile_id) VALUES (?, ?, ?, ?, ?, ?)")) {
                    bind(ps, new DistractionRule(0, r.kind(), r.pattern(), r.label(), r.allow(), r.enabled(), null));
                    ps.executeUpdate();
                }
            }
            return null;
        });
    }
}
