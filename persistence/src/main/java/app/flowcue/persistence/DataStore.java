package app.flowcue.persistence;

import java.nio.file.Path;
import java.sql.Statement;

/** Groups the repositories over one database and offers whole-database operations. */
public final class DataStore implements AutoCloseable {
    private final Database db;
    public final SettingsRepository settings;
    public final SessionRepository sessions;
    public final ProjectRepository projects;
    public final TaskRepository tasks;
    public final ProfileRepository profiles;
    public final RuleRepository rules;
    public final ScheduleRepository schedules;
    public final GoalRepository goals;
    public final PlaybackContextRepository playback;
    public final ConnectionRepository connections;

    public DataStore(Database db) {
        this.db = db;
        this.settings = new SettingsRepository(db);
        this.sessions = new SessionRepository(db);
        this.projects = new ProjectRepository(db);
        this.tasks = new TaskRepository(db);
        this.profiles = new ProfileRepository(db);
        this.rules = new RuleRepository(db);
        this.schedules = new ScheduleRepository(db);
        this.goals = new GoalRepository(db);
        this.playback = new PlaybackContextRepository(db);
        this.connections = new ConnectionRepository(db);
    }

    public static DataStore open(Path file) {
        return new DataStore(Database.open(file));
    }

    public Database database() {
        return db;
    }

    /** Deletes every row of personal data, then re-seeds the built-in profiles. */
    public void deleteAllPersonalData() {
        db.tx(c -> {
            try (Statement st = c.createStatement()) {
                for (String t : new String[]{"break_session", "focus_session", "active_session", "focus_goal",
                        "focus_schedule", "distraction_rule", "task", "focus_profile", "project", "playback_context",
                        "music_provider_connection", "preferences"}) {
                    st.executeUpdate("DELETE FROM " + t);
                }
            }
            return null;
        });
        // Outside a transaction: rewrite the file so deleted rows do not linger in free pages.
        db.read(c -> {
            try (Statement st = c.createStatement()) {
                st.execute("VACUUM");
            }
            return null;
        });
        profiles.seedDefaults();
    }

    @Override
    public void close() {
        db.close();
    }
}
