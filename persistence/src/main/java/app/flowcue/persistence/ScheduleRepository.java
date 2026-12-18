package app.flowcue.persistence;

import app.flowcue.core.model.FocusSchedule;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.stream.Collectors;

public final class ScheduleRepository {
    private final Database db;

    public ScheduleRepository(Database db) {
        this.db = db;
    }

    public FocusSchedule save(FocusSchedule s) {
        long id = db.tx(c -> {
            if (s.id() <= 0) {
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO focus_schedule (name, days, start_time, end_time, profile_id, remind, auto_start, enabled) "
                                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
                    bind(ps, s);
                    ps.executeUpdate();
                    return Rows.generatedId(ps);
                }
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE focus_schedule SET name = ?, days = ?, start_time = ?, end_time = ?, profile_id = ?, "
                            + "remind = ?, auto_start = ?, enabled = ? WHERE id = ?")) {
                bind(ps, s);
                ps.setLong(9, s.id());
                ps.executeUpdate();
                return s.id();
            }
        });
        return new FocusSchedule(id, s.name(), s.days(), s.start(), s.end(), s.profileId(), s.remind(), s.autoStart(),
                s.enabled());
    }

    private static void bind(PreparedStatement ps, FocusSchedule s) throws SQLException {
        ps.setString(1, s.name());
        ps.setString(2, s.days().stream().sorted().map(DayOfWeek::name).collect(Collectors.joining(",")));
        ps.setString(3, s.start().toString());
        ps.setString(4, s.end().toString());
        Rows.setLong(ps, 5, s.profileId());
        ps.setInt(6, s.remind() ? 1 : 0);
        ps.setInt(7, s.autoStart() ? 1 : 0);
        ps.setInt(8, s.enabled() ? 1 : 0);
    }

    public List<FocusSchedule> all() {
        return db.read(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM focus_schedule ORDER BY start_time")) {
                List<FocusSchedule> out = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        EnumSet<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
                        Arrays.stream(rs.getString("days").split(",")).filter(d -> !d.isBlank())
                                .forEach(d -> days.add(DayOfWeek.valueOf(d.strip())));
                        if (days.isEmpty()) {
                            continue;
                        }
                        out.add(new FocusSchedule(rs.getLong("id"), rs.getString("name"), days,
                                LocalTime.parse(rs.getString("start_time")), LocalTime.parse(rs.getString("end_time")),
                                Rows.getLong(rs, "profile_id"), rs.getInt("remind") != 0, rs.getInt("auto_start") != 0,
                                rs.getInt("enabled") != 0));
                    }
                }
                return out;
            }
        });
    }

    public boolean delete(long id) {
        return db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM focus_schedule WHERE id = ?")) {
                ps.setLong(1, id);
                return ps.executeUpdate() > 0;
            }
        });
    }
}
