package app.flowcue.persistence;

import app.flowcue.core.settings.AppSettings;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Persists {@link AppSettings} as one JSON preference row. */
public final class SettingsRepository {
    private static final Logger LOG = Logger.getLogger(SettingsRepository.class.getName());
    private static final String KEY = "app.settings";
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .configure(DeserializationFeature.READ_UNKNOWN_ENUM_VALUES_AS_NULL, true);

    private final Database db;

    public SettingsRepository(Database db) {
        this.db = db;
    }

    public AppSettings load() {
        String json = db.read(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT value FROM preferences WHERE key = ?")) {
                ps.setString(1, KEY);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getString(1) : null;
                }
            }
        });
        if (json == null) {
            return new AppSettings();
        }
        try {
            return JSON.readValue(json, AppSettings.class).sanitize();
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Settings were unreadable; using defaults", e);
            return new AppSettings();
        }
    }

    public void save(AppSettings settings) {
        String json;
        try {
            json = JSON.writeValueAsString(settings.clone().sanitize());
        } catch (Exception e) {
            throw new DatabaseException("Could not serialize settings", e);
        }
        db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO preferences (key, value, updated_at) VALUES (?, ?, ?) "
                            + "ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at")) {
                ps.setString(1, KEY);
                ps.setString(2, json);
                ps.setLong(3, System.currentTimeMillis());
                return ps.executeUpdate();
            }
        });
    }

    public void reset() {
        db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM preferences")) {
                return ps.executeUpdate();
            }
        });
    }
}
