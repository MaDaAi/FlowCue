package app.flowcue.persistence;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.Optional;

/**
 * Last known playback context per provider, used to restore music after a break or restart.
 * Positions are what the provider reported at save time; they are not historical guarantees.
 */
public final class PlaybackContextRepository {

    public record SavedContext(String provider, String trackUri, String trackName, String artist, String contextUri,
                               Long positionMs, String deviceId, String deviceName, boolean wasPlaying,
                               Instant savedAt) {
    }

    private final Database db;

    public PlaybackContextRepository(Database db) {
        this.db = db;
    }

    public void save(SavedContext s) {
        db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO playback_context (provider, track_uri, track_name, artist, context_uri, position_ms, "
                            + "device_id, device_name, was_playing, saved_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                            + "ON CONFLICT(provider) DO UPDATE SET track_uri = excluded.track_uri, track_name = excluded.track_name, "
                            + "artist = excluded.artist, context_uri = excluded.context_uri, position_ms = excluded.position_ms, "
                            + "device_id = excluded.device_id, device_name = excluded.device_name, "
                            + "was_playing = excluded.was_playing, saved_at = excluded.saved_at")) {
                ps.setString(1, s.provider());
                Rows.setString(ps, 2, s.trackUri());
                Rows.setString(ps, 3, s.trackName());
                Rows.setString(ps, 4, s.artist());
                Rows.setString(ps, 5, s.contextUri());
                Rows.setLong(ps, 6, s.positionMs());
                Rows.setString(ps, 7, s.deviceId());
                Rows.setString(ps, 8, s.deviceName());
                ps.setInt(9, s.wasPlaying() ? 1 : 0);
                ps.setLong(10, (s.savedAt() == null ? Instant.now() : s.savedAt()).toEpochMilli());
                return ps.executeUpdate();
            }
        });
    }

    public Optional<SavedContext> find(String provider) {
        return db.read(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM playback_context WHERE provider = ?")) {
                ps.setString(1, provider);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return Optional.empty();
                    }
                    return Optional.of(new SavedContext(rs.getString("provider"), rs.getString("track_uri"),
                            rs.getString("track_name"), rs.getString("artist"), rs.getString("context_uri"),
                            Rows.getLong(rs, "position_ms"), rs.getString("device_id"), rs.getString("device_name"),
                            rs.getInt("was_playing") != 0, Rows.getInstant(rs, "saved_at")));
                }
            }
        });
    }

    public void delete(String provider) {
        db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM playback_context WHERE provider = ?")) {
                ps.setString(1, provider);
                return ps.executeUpdate();
            }
        });
    }
}
