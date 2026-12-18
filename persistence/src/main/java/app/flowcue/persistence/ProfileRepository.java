package app.flowcue.persistence;

import app.flowcue.core.focus.SessionMode;
import app.flowcue.core.model.BreakMusicBehavior;
import app.flowcue.core.model.FocusProfile;
import app.flowcue.core.model.PlaybackPreference;
import app.flowcue.core.model.RestrictionLevel;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class ProfileRepository {
    private final Database db;

    public ProfileRepository(Database db) {
        this.db = db;
    }

    /** Creates the built-in profiles the first time the app runs. */
    public void seedDefaults() {
        if (!all().isEmpty()) {
            return;
        }
        List<FocusProfile> defaults = List.of(
                profile("Studying", SessionMode.OPEN_ENDED, 50, 10, RestrictionLevel.MUSIC_ONLY, true),
                profile("Coding", SessionMode.OPEN_ENDED, 90, 15, RestrictionLevel.MUSIC_ONLY, false),
                profile("Reading", SessionMode.COUNTDOWN, 45, 10, RestrictionLevel.MUSIC_ONLY, false),
                profile("Writing", SessionMode.POMODORO, 25, 5, RestrictionLevel.MUSIC_ONLY, false),
                profile("Work", SessionMode.OPEN_ENDED, 60, 10, RestrictionLevel.MUSIC_ONLY, false),
                profile("Deep Focus", SessionMode.COUNTDOWN, 90, 20, RestrictionLevel.GENTLE, false),
                profile("Music Only", SessionMode.OPEN_ENDED, 60, 10, RestrictionLevel.MUSIC_ONLY, false));
        db.tx(c -> {
            for (FocusProfile p : defaults) {
                insert(c, p);
            }
            return null;
        });
    }

    private static FocusProfile profile(String name, SessionMode mode, int focus, int brk, RestrictionLevel r,
                                        boolean isDefault) {
        return new FocusProfile(0, name, null, null, PlaybackPreference.SMART_RESUME, mode, focus, brk,
                BreakMusicBehavior.PAUSE, r, null, false, isDefault, true);
    }

    public FocusProfile save(FocusProfile p) {
        return db.tx(c -> {
            if (p.isDefault()) {
                try (Statement st = c.createStatement()) {
                    st.executeUpdate("UPDATE focus_profile SET is_default = 0");
                }
            }
            if (p.id() <= 0) {
                return p.withId(insert(c, p));
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE focus_profile SET name = ?, music_provider = ?, playlist_uri = ?, playback = ?, mode = ?, "
                            + "focus_minutes = ?, break_minutes = ?, break_music = ?, restriction = ?, project_id = ?, "
                            + "auto_resume = ?, is_default = ?, built_in = ? WHERE id = ?")) {
                bind(ps, p);
                ps.setLong(14, p.id());
                ps.executeUpdate();
            }
            return p;
        });
    }

    private static long insert(java.sql.Connection c, FocusProfile p) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO focus_profile (name, music_provider, playlist_uri, playback, mode, focus_minutes, "
                        + "break_minutes, break_music, restriction, project_id, auto_resume, is_default, built_in) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            bind(ps, p);
            ps.executeUpdate();
            return Rows.generatedId(ps);
        }
    }

    private static void bind(PreparedStatement ps, FocusProfile p) throws SQLException {
        ps.setString(1, p.name());
        Rows.setString(ps, 2, p.musicProvider());
        Rows.setString(ps, 3, p.playlistUri());
        ps.setString(4, p.playback().name());
        ps.setString(5, p.mode().name());
        ps.setInt(6, p.focusMinutes());
        ps.setInt(7, p.breakMinutes());
        ps.setString(8, p.breakMusic().name());
        ps.setString(9, p.restriction().name());
        Rows.setLong(ps, 10, p.projectId());
        ps.setInt(11, p.autoResume() ? 1 : 0);
        ps.setInt(12, p.isDefault() ? 1 : 0);
        ps.setInt(13, p.builtIn() ? 1 : 0);
    }

    public List<FocusProfile> all() {
        return db.read(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM focus_profile ORDER BY id")) {
                List<FocusProfile> out = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        out.add(map(rs));
                    }
                }
                return out;
            }
        });
    }

    public Optional<FocusProfile> find(long id) {
        return all().stream().filter(p -> p.id() == id).findFirst();
    }

    public Optional<FocusProfile> findDefault() {
        List<FocusProfile> all = all();
        return all.stream().filter(FocusProfile::isDefault).findFirst().or(() -> all.stream().findFirst());
    }

    public FocusProfile duplicate(long id) {
        FocusProfile src = find(id).orElseThrow(() -> new DatabaseException("Profile not found"));
        String name = src.name().length() > 52 ? src.name().substring(0, 52) : src.name();
        return save(src.copyNamed(name + " (copy)"));
    }

    /** Deletes a profile. The last remaining profile cannot be deleted. */
    public boolean delete(long id) {
        List<FocusProfile> all = all();
        if (all.size() <= 1) {
            throw new DatabaseException("Keep at least one focus profile");
        }
        boolean wasDefault = all.stream().anyMatch(p -> p.id() == id && p.isDefault());
        boolean deleted = db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM focus_profile WHERE id = ?")) {
                ps.setLong(1, id);
                return ps.executeUpdate() > 0;
            }
        });
        if (deleted && wasDefault) {
            all().stream().findFirst().ifPresent(p -> save(p.withDefault(true)));
        }
        return deleted;
    }

    static FocusProfile map(ResultSet rs) throws SQLException {
        return new FocusProfile(rs.getLong("id"), rs.getString("name"), rs.getString("music_provider"),
                rs.getString("playlist_uri"),
                Rows.enumOr(PlaybackPreference.class, rs.getString("playback"), PlaybackPreference.SMART_RESUME),
                Rows.enumOr(SessionMode.class, rs.getString("mode"), SessionMode.OPEN_ENDED),
                rs.getInt("focus_minutes"), rs.getInt("break_minutes"),
                Rows.enumOr(BreakMusicBehavior.class, rs.getString("break_music"), BreakMusicBehavior.PAUSE),
                Rows.enumOr(RestrictionLevel.class, rs.getString("restriction"), RestrictionLevel.MUSIC_ONLY),
                Rows.getLong(rs, "project_id"), rs.getInt("auto_resume") != 0, rs.getInt("is_default") != 0,
                rs.getInt("built_in") != 0);
    }
}
