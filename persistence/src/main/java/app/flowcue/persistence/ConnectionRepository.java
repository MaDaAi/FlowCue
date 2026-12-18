package app.flowcue.persistence;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.Optional;

/** Non-secret metadata about connected music providers (display name, scopes). */
public final class ConnectionRepository {
    public record Connection(String provider, String displayName, Instant connectedAt, String scopes) {
    }

    private final Database db;

    public ConnectionRepository(Database db) {
        this.db = db;
    }

    public void save(Connection c0) {
        db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO music_provider_connection (provider, display_name, connected_at, scopes) VALUES (?, ?, ?, ?) "
                            + "ON CONFLICT(provider) DO UPDATE SET display_name = excluded.display_name, "
                            + "connected_at = excluded.connected_at, scopes = excluded.scopes")) {
                ps.setString(1, c0.provider());
                Rows.setString(ps, 2, c0.displayName());
                ps.setLong(3, c0.connectedAt().toEpochMilli());
                Rows.setString(ps, 4, c0.scopes());
                return ps.executeUpdate();
            }
        });
    }

    public Optional<Connection> find(String provider) {
        return db.read(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM music_provider_connection WHERE provider = ?")) {
                ps.setString(1, provider);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(new Connection(rs.getString("provider"), rs.getString("display_name"),
                            Rows.getInstant(rs, "connected_at"), rs.getString("scopes"))) : Optional.empty();
                }
            }
        });
    }

    public void delete(String provider) {
        db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM music_provider_connection WHERE provider = ?")) {
                ps.setString(1, provider);
                return ps.executeUpdate();
            }
        });
    }
}
