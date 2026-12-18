package app.flowcue.app;

import app.flowcue.analytics.DataExporter;
import app.flowcue.analytics.InsightsService;
import app.flowcue.app.service.DistractionMonitor;
import app.flowcue.app.service.MusicService;
import app.flowcue.app.service.Notifier;
import app.flowcue.app.service.ScheduleService;
import app.flowcue.app.service.SessionController;
import app.flowcue.core.focus.FocusEngine;
import app.flowcue.core.python.PythonRunner;
import app.flowcue.core.settings.AppSettings;
import app.flowcue.core.time.SystemClock;
import app.flowcue.persistence.DataStore;
import app.flowcue.persistence.Database;
import app.flowcue.platform.Platform;
import app.flowcue.platform.Platforms;
import app.flowcue.security.SecretStore;
import app.flowcue.security.SecretStores;

import java.nio.file.Path;
import java.time.ZoneId;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Composition root: creates every service once and owns the background executors.
 * Blocking work (database, network, subprocesses) never runs on the JavaFX thread.
 */
public final class AppContext implements AutoCloseable {
    private static final Logger LOG = Logger.getLogger(AppContext.class.getName());

    public final Path dataDir;
    public final DataStore store;
    public final Platform platform;
    public final SecretStore secrets;
    public final FocusEngine engine;
    public final ExecutorService core = Executors.newSingleThreadExecutor(named("flowcue-core"));
    public final ExecutorService io = Executors.newFixedThreadPool(2, named("flowcue-io"));
    public final ExecutorService musicThread = Executors.newSingleThreadExecutor(named("flowcue-music"));
    public final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(named("flowcue-timer"));
    public final ZoneId zone = ZoneId.systemDefault();
    public final InsightsService insights;
    public final DataExporter exporter;
    public final Notifier notifier;
    public final MusicService music;
    public final SessionController session;
    public final DistractionMonitor distractions;
    public final ScheduleService schedules;

    private volatile AppSettings settings;
    private volatile Optional<PythonRunner> python;
    private final Path databaseRecoveredFrom;

    public AppContext(Path dataDir) {
        this.dataDir = dataDir;
        Database db = Database.open(dataDir.resolve("flowcue.db"));
        this.databaseRecoveredFrom = db.recoveredFromCorruption();
        this.store = new DataStore(db);
        store.profiles.seedDefaults();
        int repaired = store.sessions.repairOrphans();
        if (repaired > 0) {
            LOG.info("Closed " + repaired + " session(s) left open by an earlier crash");
        }
        this.settings = store.settings.load();
        this.platform = Platforms.current();
        this.secrets = SecretStores.platformDefault(dataDir);
        this.engine = new FocusEngine(SystemClock.INSTANCE, store.sessions);
        engine.setSleepBehavior(settings.sleepBehavior);
        this.insights = new InsightsService(store, zone);
        this.exporter = new DataExporter(store, zone);
        this.notifier = new Notifier(this);
        this.music = new MusicService(this);
        this.session = new SessionController(this);
        this.distractions = new DistractionMonitor(this);
        this.schedules = new ScheduleService(this);
    }

    private static ThreadFactory named(String name) {
        AtomicInteger n = new AtomicInteger();
        return r -> {
            Thread t = new Thread(r, name + "-" + n.incrementAndGet());
            t.setDaemon(true);
            t.setUncaughtExceptionHandler((th, e) -> LOG.log(Level.SEVERE, "Uncaught in " + th.getName(), e));
            return t;
        };
    }

    public AppSettings settings() {
        return settings;
    }

    /** Applies a change to a copy of the settings and persists it in the background. */
    public void updateSettings(Consumer<AppSettings> change) {
        AppSettings copy = settings.clone();
        change.accept(copy);
        copy.sanitize();
        settings = copy;
        engine.setSleepBehavior(copy.sleepBehavior);
        io.execute(() -> {
            try {
                store.settings.save(copy);
            } catch (RuntimeException e) {
                LOG.log(Level.WARNING, "Could not save settings", e);
                notifier.banner("Settings couldn't be saved. They'll apply until you restart.", Notifier.Level.ERROR);
            }
        });
    }

    /** Python is discovered lazily and only once; absence is a normal, supported state. */
    public synchronized Optional<PythonRunner> python() {
        if (python == null) {
            python = PythonRunner.discover(AppPaths.pythonTools());
        }
        return python;
    }

    public Path databaseRecoveredFrom() {
        return databaseRecoveredFrom;
    }

    public <T> CompletableFuture<T> async(java.util.function.Supplier<T> work) {
        return CompletableFuture.supplyAsync(work, io);
    }

    @Override
    public void close() {
        try {
            session.shutdown();
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Session shutdown failed", e);
        }
        distractions.stop();
        schedules.stop();
        platform.hotkeys().unregisterAll();
        music.shutdown();
        scheduler.shutdownNow();
        core.shutdown();
        musicThread.shutdown();
        io.shutdown();
        try {
            core.awaitTermination(3, TimeUnit.SECONDS);
            io.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        store.close();
    }
}
