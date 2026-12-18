package app.flowcue.persistence;

import app.flowcue.core.focus.ActiveCheckpoint;
import app.flowcue.core.focus.BreakRecord;
import app.flowcue.core.focus.SessionConfig;
import app.flowcue.core.focus.SessionMode;
import app.flowcue.core.focus.SessionRecord;
import app.flowcue.core.focus.SessionStatus;
import app.flowcue.core.focus.SessionStore;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Session history and the crash-recovery checkpoint. Implements the engine's {@link SessionStore}. */
public final class SessionRepository implements SessionStore {
    static final String ACTIVE = "ACTIVE";

    private final Database db;

    public SessionRepository(Database db) {
        this.db = db;
    }

    @Override
    public long createSession(Instant startedAt, SessionConfig config) {
        return db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO focus_session (started_at, mode, status, profile_id, task_id, project_id, intention) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
                ps.setLong(1, startedAt.toEpochMilli());
                ps.setString(2, config.mode().name());
                ps.setString(3, ACTIVE);
                Rows.setLong(ps, 4, config.profileId());
                Rows.setLong(ps, 5, config.taskId());
                Rows.setLong(ps, 6, config.projectId());
                Rows.setString(ps, 7, config.intention());
                ps.executeUpdate();
                return Rows.generatedId(ps);
            }
        });
    }

    @Override
    public void saveBreak(BreakRecord r) {
        if (r.sessionId() <= 0) {
            return;
        }
        db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO break_session (session_id, started_at, ended_at, actual_ms, planned_ms) "
                            + "SELECT ?, ?, ?, ?, ? WHERE EXISTS (SELECT 1 FROM focus_session WHERE id = ?)")) {
                ps.setLong(1, r.sessionId());
                ps.setLong(2, r.startedAt().toEpochMilli());
                ps.setLong(3, r.endedAt().toEpochMilli());
                ps.setLong(4, Math.max(0, r.actualMillis()));
                Rows.setLong(ps, 5, r.plannedMillis());
                ps.setLong(6, r.sessionId());
                return ps.executeUpdate();
            }
        });
    }

    @Override
    public void saveCheckpoint(ActiveCheckpoint cp) {
        String payload = CheckpointCodec.encode(cp);
        db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO active_session (id, payload, saved_at) VALUES (1, ?, ?) "
                            + "ON CONFLICT(id) DO UPDATE SET payload = excluded.payload, saved_at = excluded.saved_at")) {
                ps.setString(1, payload);
                ps.setLong(2, cp.savedAt().toEpochMilli());
                ps.executeUpdate();
            }
            // keep the history row roughly up to date so a hard crash loses at most one interval
            if (cp.sessionId() > 0) {
                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE focus_session SET focus_ms = ?, break_ms = ?, break_count = ?, task_id = ?, project_id = ? "
                                + "WHERE id = ? AND status = 'ACTIVE'")) {
                    ps.setLong(1, cp.focusMillis());
                    ps.setLong(2, cp.breakMillis());
                    ps.setInt(3, cp.breakCount());
                    Rows.setLong(ps, 4, cp.config() == null ? null : cp.config().taskId());
                    Rows.setLong(ps, 5, cp.config() == null ? null : cp.config().projectId());
                    ps.setLong(6, cp.sessionId());
                    ps.executeUpdate();
                }
            }
            return null;
        });
    }

    @Override
    public Optional<ActiveCheckpoint> loadCheckpoint() {
        String payload = db.read(c -> {
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("SELECT payload FROM active_session WHERE id = 1")) {
                return rs.next() ? rs.getString(1) : null;
            }
        });
        if (payload == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(CheckpointCodec.decode(payload));
        } catch (DatabaseException e) {
            clearCheckpoint();
            return Optional.empty();
        }
    }

    @Override
    public void clearCheckpoint() {
        db.tx(c -> {
            try (Statement st = c.createStatement()) {
                return st.executeUpdate("DELETE FROM active_session");
            }
        });
    }

    @Override
    public void finishSession(SessionRecord r) {
        if (r.id() <= 0) {
            return;
        }
        db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE focus_session SET ended_at = ?, focus_ms = ?, break_ms = ?, break_count = ?, status = ?, "
                            + "task_id = ?, project_id = ?, intention = ? WHERE id = ?")) {
                ps.setLong(1, r.endedAt().toEpochMilli());
                ps.setLong(2, Math.max(0, r.focusMillis()));
                ps.setLong(3, Math.max(0, r.breakMillis()));
                ps.setInt(4, r.breakCount());
                ps.setString(5, r.status().name());
                Rows.setLong(ps, 6, r.taskId());
                Rows.setLong(ps, 7, r.projectId());
                Rows.setString(ps, 8, r.intention());
                ps.setLong(9, r.id());
                return ps.executeUpdate();
            }
        });
    }

    /**
     * Closes "ACTIVE" rows that no checkpoint refers to (left behind by a crash before the first
     * checkpoint). Returns the number of rows repaired.
     */
    public int repairOrphans() {
        Long keep = loadCheckpoint().map(ActiveCheckpoint::sessionId).orElse(-1L);
        return db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE focus_session SET status = 'INTERRUPTED', ended_at = COALESCE(ended_at, started_at + focus_ms + break_ms) "
                            + "WHERE status = 'ACTIVE' AND id <> ?")) {
                ps.setLong(1, keep);
                return ps.executeUpdate();
            }
        });
    }

    /** Finished sessions that started in [from, to), newest first. */
    public List<SessionRecord> findBetween(Instant from, Instant to) {
        return db.read(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT * FROM focus_session WHERE status <> 'ACTIVE' AND started_at >= ? AND started_at < ? "
                            + "ORDER BY started_at DESC")) {
                ps.setLong(1, from.toEpochMilli());
                ps.setLong(2, to.toEpochMilli());
                return readAll(ps);
            }
        });
    }

    public List<SessionRecord> recent(int limit) {
        return db.read(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT * FROM focus_session WHERE status <> 'ACTIVE' ORDER BY started_at DESC LIMIT ?")) {
                ps.setInt(1, Math.max(1, Math.min(limit, 10_000)));
                return readAll(ps);
            }
        });
    }

    public List<SessionRecord> all() {
        return db.read(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT * FROM focus_session WHERE status <> 'ACTIVE' ORDER BY started_at")) {
                return readAll(ps);
            }
        });
    }

    public List<BreakRecord> breaksFor(long sessionId) {
        return db.read(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT * FROM break_session WHERE session_id = ? ORDER BY started_at")) {
                ps.setLong(1, sessionId);
                List<BreakRecord> out = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        out.add(new BreakRecord(rs.getLong("session_id"), Rows.getInstant(rs, "started_at"),
                                Rows.getInstant(rs, "ended_at"), rs.getLong("actual_ms"), Rows.getLong(rs, "planned_ms")));
                    }
                }
                return out;
            }
        });
    }

    public List<BreakRecord> allBreaks() {
        return db.read(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM break_session ORDER BY started_at")) {
                List<BreakRecord> out = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        out.add(new BreakRecord(rs.getLong("session_id"), Rows.getInstant(rs, "started_at"),
                                Rows.getInstant(rs, "ended_at"), rs.getLong("actual_ms"), Rows.getLong(rs, "planned_ms")));
                    }
                }
                return out;
            }
        });
    }

    public boolean delete(long id) {
        return db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM focus_session WHERE id = ? AND status <> 'ACTIVE'")) {
                ps.setLong(1, id);
                return ps.executeUpdate() > 0;
            }
        });
    }

    public int deleteAllHistory() {
        return db.tx(c -> {
            try (Statement st = c.createStatement()) {
                return st.executeUpdate("DELETE FROM focus_session WHERE status <> 'ACTIVE'");
            }
        });
    }

    private static List<SessionRecord> readAll(PreparedStatement ps) throws SQLException {
        List<SessionRecord> out = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(map(rs));
            }
        }
        return out;
    }

    static SessionRecord map(ResultSet rs) throws SQLException {
        Instant start = Rows.getInstant(rs, "started_at");
        Instant end = Rows.getInstant(rs, "ended_at");
        return new SessionRecord(rs.getLong("id"), start, end == null ? start : end,
                rs.getLong("focus_ms"), rs.getLong("break_ms"), rs.getInt("break_count"),
                Rows.enumOr(SessionMode.class, rs.getString("mode"), SessionMode.OPEN_ENDED),
                Rows.enumOr(SessionStatus.class, rs.getString("status"), SessionStatus.INTERRUPTED),
                Rows.getLong(rs, "profile_id"), Rows.getLong(rs, "task_id"), Rows.getLong(rs, "project_id"),
                rs.getString("intention"));
    }
}
