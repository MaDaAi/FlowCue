package app.flowcue.persistence;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Owns the single SQLite connection. All access is serialized through {@link #read} and
 * {@link #tx}; callers on the JavaFX thread must hop to a background executor first.
 *
 * <p>Migrations live in {@code /db/V{n}__*.sql} and are applied in order inside a transaction,
 * after a file backup. A database that SQLite reports as corrupt is moved aside (never deleted)
 * and a fresh one is created, and {@link #recoveredFromCorruption()} reports it to the UI.
 */
public final class Database implements AutoCloseable {
    private static final Logger LOG = Logger.getLogger(Database.class.getName());
    public static final int LATEST_VERSION = 1;
    private static final String[] MIGRATIONS = {"/db/V1__initial.sql"};

    private final Path file;
    private Connection connection;
    private Path quarantined;

    private Database(Path file) {
        this.file = file;
    }

    /** Opens (creating if needed) and migrates the database at {@code file}. */
    public static Database open(Path file) {
        Database db = new Database(Objects.requireNonNull(file));
        db.init();
        return db;
    }

    /** In-memory database for tests. */
    public static Database inMemory() {
        Database db = new Database(null);
        db.init();
        return db;
    }

    private void init() {
        try {
            connect();
            integrityCheck();
            migrate();
        } catch (SQLException | DatabaseException e) {
            if (file == null || !looksCorrupt(e)) {
                closeQuietly();
                throw e instanceof DatabaseException de ? de : new DatabaseException("Could not open database", e);
            }
            LOG.log(Level.SEVERE, "Database appears corrupt; moving it aside and starting fresh", e);
            quarantine();
            try {
                connect();
                migrate();
            } catch (SQLException | DatabaseException e2) {
                closeQuietly();
                throw new DatabaseException("Could not create a fresh database", e2);
            }
        }
    }

    private void connect() throws SQLException {
        String url;
        if (file == null) {
            url = "jdbc:sqlite::memory:";
        } else {
            try {
                Files.createDirectories(file.toAbsolutePath().getParent());
            } catch (IOException e) {
                throw new DatabaseException("Cannot create data folder", e);
            }
            url = "jdbc:sqlite:" + file.toAbsolutePath();
        }
        connection = DriverManager.getConnection(url);
        try (Statement st = connection.createStatement()) {
            st.execute("PRAGMA foreign_keys = ON");
            st.execute("PRAGMA busy_timeout = 5000");
            st.execute("PRAGMA secure_delete = ON");
            if (file != null) {
                st.execute("PRAGMA journal_mode = WAL");
                st.execute("PRAGMA synchronous = NORMAL");
            }
        }
    }

    private void integrityCheck() throws SQLException {
        try (Statement st = connection.createStatement(); ResultSet rs = st.executeQuery("PRAGMA quick_check")) {
            if (rs.next() && !"ok".equalsIgnoreCase(rs.getString(1))) {
                throw new DatabaseException("Integrity check failed: " + rs.getString(1));
            }
        }
    }

    private static boolean looksCorrupt(Exception e) {
        String m = String.valueOf(e.getMessage()).toLowerCase();
        return m.contains("corrupt") || m.contains("not a database") || m.contains("integrity check failed")
                || m.contains("malformed");
    }

    private void quarantine() {
        closeQuietly();
        String suffix = ".corrupt-" + System.currentTimeMillis();
        try {
            quarantined = file.resolveSibling(file.getFileName() + suffix);
            Files.move(file, quarantined, StandardCopyOption.REPLACE_EXISTING);
            for (String ext : new String[]{"-wal", "-shm"}) {
                Path p = file.resolveSibling(file.getFileName() + ext);
                if (Files.exists(p)) {
                    Files.move(p, file.resolveSibling(file.getFileName() + suffix + ext),
                            StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } catch (IOException e) {
            throw new DatabaseException("Database is corrupt and could not be moved aside", e);
        }
    }

    private void migrate() throws SQLException {
        try (Statement st = connection.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS schema_version (version INTEGER NOT NULL)");
        }
        int current = currentVersion();
        if (current > LATEST_VERSION) {
            throw new DatabaseException("This database was created by a newer FlowCue (schema v" + current
                    + "). Please update FlowCue.");
        }
        if (current < LATEST_VERSION && current > 0 && file != null) {
            backup("pre-v" + LATEST_VERSION);
        }
        for (int v = current + 1; v <= LATEST_VERSION; v++) {
            String sql = loadScript(MIGRATIONS[v - 1]);
            boolean auto = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try (Statement st = connection.createStatement()) {
                for (String stmt : splitStatements(sql)) {
                    st.execute(stmt);
                }
                st.execute("DELETE FROM schema_version");
                st.execute("INSERT INTO schema_version (version) VALUES (" + v + ")");
                connection.commit();
                LOG.info("Applied database migration v" + v);
            } catch (SQLException e) {
                connection.rollback();
                throw new DatabaseException("Migration to v" + v + " failed; database left unchanged", e);
            } finally {
                connection.setAutoCommit(auto);
            }
        }
    }

    public int currentVersion() throws SQLException {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT MAX(version) FROM schema_version")) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private void backup(String tag) {
        try {
            Path target = file.resolveSibling(file.getFileName() + "." + tag + ".bak");
            try (Statement st = connection.createStatement()) {
                st.execute("VACUUM INTO '" + target.toAbsolutePath().toString().replace("'", "''") + "'");
            }
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "Backup before migration failed", e);
        }
    }

    static List<String> splitStatements(String script) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String line : script.split("\\R")) {
            String t = line.strip();
            if (t.startsWith("--") || t.isEmpty()) {
                continue;
            }
            cur.append(line).append('\n');
            if (t.endsWith(";")) {
                out.add(cur.toString().strip().replaceAll(";$", ""));
                cur.setLength(0);
            }
        }
        if (!cur.toString().isBlank()) {
            out.add(cur.toString().strip());
        }
        return out;
    }

    private static String loadScript(String resource) {
        try (InputStream in = Database.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new DatabaseException("Missing migration " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new DatabaseException("Cannot read migration " + resource, e);
        }
    }

    /** Runs a read-only operation. */
    public synchronized <T> T read(SqlFunction<T> fn) {
        ensureOpen();
        try {
            return fn.apply(connection);
        } catch (SQLException e) {
            throw new DatabaseException("Database read failed", e);
        }
    }

    /** Runs an operation inside a transaction; rolls back on any failure. */
    public synchronized <T> T tx(SqlFunction<T> fn) {
        ensureOpen();
        try {
            connection.setAutoCommit(false);
            try {
                T r = fn.apply(connection);
                connection.commit();
                return r;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new DatabaseException("Database write failed", e);
        }
    }

    private void ensureOpen() {
        if (connection == null) {
            throw new DatabaseException("Database is closed");
        }
    }

    public Path file() {
        return file;
    }

    /** Non-null if a corrupt database was moved aside on open. */
    public Path recoveredFromCorruption() {
        return quarantined;
    }

    private void closeQuietly() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ignored) {
                // closing anyway
            }
            connection = null;
        }
    }

    @Override
    public synchronized void close() {
        closeQuietly();
    }
}
