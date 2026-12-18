package app.flowcue.persistence;

import app.flowcue.core.focus.*;
import app.flowcue.core.model.*;
import app.flowcue.core.settings.AppSettings;
import app.flowcue.core.settings.ThemeMode;
import app.flowcue.core.time.ManualClock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.*;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PersistenceTest {
    DataStore store;

    @BeforeEach
    void open() {
        store = new DataStore(Database.inMemory());
        store.profiles.seedDefaults();
    }

    @AfterEach
    void close() {
        store.close();
    }

    @Test
    void migrationCreatesLatestSchema() throws Exception {
        assertEquals(Database.LATEST_VERSION, store.database().currentVersion());
    }

    @Test
    void settingsRoundTripAndDefaults() {
        AppSettings defaults = store.settings.load();
        assertEquals(ThemeMode.DARK, defaults.theme);
        defaults.theme = ThemeMode.LIGHT;
        defaults.focusMinutes = 42;
        defaults.shortcuts.put("toggleFocus", "Ctrl+Shift+1");
        store.settings.save(defaults);
        AppSettings loaded = store.settings.load();
        assertEquals(ThemeMode.LIGHT, loaded.theme);
        assertEquals(42, loaded.focusMinutes);
        assertEquals("Ctrl+Shift+1", loaded.shortcuts.get("toggleFocus"));
    }

    @Test
    void settingsSanitizeBadValuesAndStrictNeedsAck() {
        AppSettings s = new AppSettings();
        s.focusMinutes = -5;
        s.accentColor = "red; -fx-background-image: url(x)";
        s.restrictionLevel = RestrictionLevel.STRICT;
        s.spotifyClientId = "bad id with spaces";
        store.settings.save(s);
        AppSettings l = store.settings.load();
        assertEquals(50, l.focusMinutes);
        assertEquals("#A7E8BC", l.accentColor);
        assertEquals(RestrictionLevel.GENTLE, l.restrictionLevel);
        assertNull(l.spotifyClientId);
    }

    private static void run(ManualClock clock, FocusEngine engine, Duration d) {
        for (long i = 0; i < d.getSeconds(); i++) {
            clock.advance(Duration.ofSeconds(1));
            engine.tick();
        }
    }

    @Test
    void engineSessionsArePersisted() {
        ManualClock clock = new ManualClock(Instant.parse("2026-05-01T08:00:00Z"));
        FocusEngine engine = new FocusEngine(clock, store.sessions);
        engine.lockIn(SessionConfig.openEnded().withIntention("Chapter 3"));
        run(clock, engine, Duration.ofMinutes(25));
        engine.takeBreak(Duration.ofMinutes(5));
        run(clock, engine, Duration.ofMinutes(4));
        engine.resumeFocus();
        run(clock, engine, Duration.ofMinutes(10));
        engine.endSession();

        List<SessionRecord> all = store.sessions.all();
        assertEquals(1, all.size());
        SessionRecord r = all.get(0);
        assertEquals(35 * 60_000, r.focusMillis());
        assertEquals(4 * 60_000, r.breakMillis());
        assertEquals(SessionStatus.COMPLETED, r.status());
        assertEquals("Chapter 3", r.intention());
        assertEquals(1, store.sessions.breaksFor(r.id()).size());
        assertTrue(store.sessions.loadCheckpoint().isEmpty());
    }

    @Test
    void checkpointRoundTripAndRecovery() {
        ManualClock clock = new ManualClock(Instant.parse("2026-05-01T08:00:00Z"));
        FocusEngine engine = new FocusEngine(clock, store.sessions);
        PomodoroSettings p = new PomodoroSettings(Duration.ofMinutes(25), Duration.ofMinutes(5), Duration.ofMinutes(15), 4, true);
        engine.lockIn(new SessionConfig(SessionMode.POMODORO, null, p, Duration.ofMinutes(5), true, null, null, null, "x"));
        run(clock, engine, Duration.ofMinutes(10));
        ActiveCheckpoint cp = store.sessions.loadCheckpoint().orElseThrow();
        assertEquals(SessionMode.POMODORO, cp.config().mode());
        assertEquals(p, cp.config().pomodoro());
        assertTrue(cp.focusMillis() >= 10 * 60_000);

        // the active row is not in history yet
        assertTrue(store.sessions.all().isEmpty());

        FocusEngine restarted = new FocusEngine(clock, store.sessions);
        restarted.recover(restarted.pendingRecovery().orElseThrow());
        assertEquals(FocusState.FOCUS, restarted.state());
        restarted.endSession();
        assertEquals(1, store.sessions.all().size());
    }

    @Test
    void orphanActiveRowsAreRepaired() {
        long id = store.sessions.createSession(Instant.now(), SessionConfig.openEnded());
        assertEquals(1, store.sessions.repairOrphans());
        assertEquals(SessionStatus.INTERRUPTED, store.sessions.all().get(0).status());
        assertEquals(id, store.sessions.all().get(0).id());
    }

    @Test
    void corruptCheckpointIsDiscarded() {
        store.database().tx(c -> c.createStatement().executeUpdate(
                "INSERT INTO active_session (id, payload, saved_at) VALUES (1, '{not json', 0)"));
        assertTrue(store.sessions.loadCheckpoint().isEmpty());
    }

    @Test
    void projectsTasksAndFocusTime() {
        Project proj = store.projects.save(new Project(0, "Linear Algebra", "#88AAFF", "MATH 221", false, null));
        TaskItem t = store.tasks.save(new TaskItem(0, "Problem set 4", null, TaskPriority.HIGH,
                LocalDate.of(2026, 5, 3), 90, proj.id(), false, null, null, 0));
        long sid = store.sessions.createSession(Instant.now(), SessionConfig.openEnded().withTask(t.id(), proj.id()));
        store.sessions.finishSession(new SessionRecord(sid, Instant.now(), Instant.now(), 1_800_000, 0, 0,
                SessionMode.OPEN_ENDED, SessionStatus.COMPLETED, null, t.id(), proj.id(), null));
        TaskItem loaded = store.tasks.find(t.id()).orElseThrow();
        assertEquals(1_800_000, loaded.focusMillis());
        assertEquals(TaskPriority.HIGH, loaded.priority());

        TaskItem done = store.tasks.save(loaded.withCompleted(true, Instant.now()));
        assertTrue(done.completed());
        assertTrue(store.tasks.all(false).isEmpty());

        // deleting the project keeps the task and the session but clears the link
        assertTrue(store.projects.delete(proj.id()));
        assertNull(store.tasks.find(t.id()).orElseThrow().projectId());
        assertNull(store.sessions.all().get(0).projectId());

        assertTrue(store.tasks.delete(t.id()));
        assertNull(store.sessions.all().get(0).taskId());
    }

    @Test
    void validationRejectsBadInput() {
        assertThrows(IllegalArgumentException.class, () -> new Project(0, "  ", null, null, false, null));
        assertThrows(IllegalArgumentException.class, () -> new Project(0, "x", "blue", null, false, null));
        assertThrows(IllegalArgumentException.class, () -> new TaskItem(0, "", null, null, null, null, null, false, null, null, 0));
        assertThrows(IllegalArgumentException.class, () -> new FocusGoal(0, GoalType.PROJECT_WEEKLY_MINUTES, 60, null, true));
    }

    @Test
    void sqlInjectionIsInert() {
        String evil = "x'); DROP TABLE task; --";
        TaskItem t = store.tasks.save(new TaskItem(0, evil, null, null, null, null, null, false, null, null, 0));
        assertEquals(evil, store.tasks.find(t.id()).orElseThrow().title());
        assertEquals(1, store.tasks.all(true).size());
    }

    @Test
    void profilesSeedDuplicateDefaultDelete() {
        List<FocusProfile> all = store.profiles.all();
        assertEquals(7, all.size());
        assertEquals("Studying", store.profiles.findDefault().orElseThrow().name());
        store.profiles.seedDefaults();
        assertEquals(7, store.profiles.all().size(), "seeding is idempotent");

        FocusProfile coding = all.stream().filter(p -> p.name().equals("Coding")).findFirst().orElseThrow();
        FocusProfile copy = store.profiles.duplicate(coding.id());
        assertEquals("Coding (copy)", copy.name());
        store.profiles.save(copy.withDefault(true));
        assertEquals(copy.id(), store.profiles.findDefault().orElseThrow().id());
        assertEquals(1, store.profiles.all().stream().filter(FocusProfile::isDefault).count());

        store.profiles.delete(copy.id());
        assertTrue(store.profiles.findDefault().isPresent());
        assertEquals(1, store.profiles.all().stream().filter(FocusProfile::isDefault).count());
    }

    @Test
    void cannotDeleteLastProfile() {
        List<FocusProfile> all = store.profiles.all();
        for (int i = 1; i < all.size(); i++) {
            store.profiles.delete(all.get(i).id());
        }
        assertThrows(DatabaseException.class, () -> store.profiles.delete(all.get(0).id()));
    }

    @Test
    void rulesSchedulesGoals() {
        store.rules.save(new DistractionRule(0, RuleKind.APP, "Discord.exe", "Discord", false, true, null));
        store.rules.save(new DistractionRule(0, RuleKind.WEBSITE, "shorts", null, false, true, null));
        assertEquals(2, store.rules.all().size());
        assertEquals("discord.exe", store.rules.all().stream().filter(r -> r.kind() == RuleKind.APP).findFirst().orElseThrow().pattern());
        store.rules.replaceAll(List.of(new DistractionRule(0, RuleKind.APP, "steam", null, false, true, null)));
        assertEquals(1, store.rules.all().size());

        FocusSchedule s = store.schedules.save(new FocusSchedule(0, "Evening", EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY),
                LocalTime.of(19, 0), LocalTime.of(21, 0), null, true, false, true));
        FocusSchedule loaded = store.schedules.all().get(0);
        assertEquals(s.days(), loaded.days());
        assertEquals(LocalTime.of(19, 0), loaded.start());

        store.goals.save(new FocusGoal(0, GoalType.DAILY_FOCUS_MINUTES, 120, null, true));
        assertEquals(120, store.goals.all().get(0).target());
    }

    @Test
    void playbackContextAndConnections() {
        store.playback.save(new PlaybackContextRepository.SavedContext("spotify", "spotify:track:1", "Song", "Artist",
                "spotify:playlist:9", 12345L, "dev", "Laptop", true, Instant.now()));
        var ctx = store.playback.find("spotify").orElseThrow();
        assertEquals(12345L, ctx.positionMs());
        store.connections.save(new ConnectionRepository.Connection("spotify", "Me", Instant.now(), "a b"));
        assertTrue(store.connections.find("spotify").isPresent());
        store.connections.delete("spotify");
        assertTrue(store.connections.find("spotify").isEmpty());
    }

    @Test
    void deleteSingleSessionAndAllHistory() {
        long a = store.sessions.createSession(Instant.now(), SessionConfig.openEnded());
        store.sessions.finishSession(new SessionRecord(a, Instant.now(), Instant.now(), 1000, 0, 0,
                SessionMode.OPEN_ENDED, SessionStatus.COMPLETED, null, null, null, null));
        long b = store.sessions.createSession(Instant.now(), SessionConfig.openEnded());
        store.sessions.finishSession(new SessionRecord(b, Instant.now(), Instant.now(), 1000, 0, 0,
                SessionMode.OPEN_ENDED, SessionStatus.COMPLETED, null, null, null, null));
        assertTrue(store.sessions.delete(a));
        assertEquals(1, store.sessions.all().size());
        assertEquals(1, store.sessions.deleteAllHistory());
        assertTrue(store.sessions.all().isEmpty());
    }

    @Test
    void deleteAllPersonalData() {
        store.projects.save(new Project(0, "P", null, null, false, null));
        store.tasks.save(new TaskItem(0, "T", null, null, null, null, null, false, null, null, 0));
        AppSettings s = new AppSettings();
        s.focusMinutes = 33;
        store.settings.save(s);
        store.deleteAllPersonalData();
        assertTrue(store.projects.all(true).isEmpty());
        assertTrue(store.tasks.all(true).isEmpty());
        assertEquals(50, store.settings.load().focusMinutes);
        assertEquals(7, store.profiles.all().size(), "built-in profiles are re-seeded");
    }

    @Test
    void fileDatabasePersistsAcrossReopen(@TempDir Path dir) {
        Path f = dir.resolve("flowcue.db");
        try (DataStore a = DataStore.open(f)) {
            a.projects.save(new Project(0, "Persisted", null, null, false, null));
        }
        try (DataStore b = DataStore.open(f)) {
            assertEquals("Persisted", b.projects.all(false).get(0).name());
        }
    }

    @Test
    void corruptDatabaseIsQuarantinedNotDeleted(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("flowcue.db");
        Files.writeString(f, "this is definitely not an sqlite file, just garbage bytes ".repeat(200));
        try (DataStore s = DataStore.open(f)) {
            assertNotNull(s.database().recoveredFromCorruption());
            assertTrue(Files.exists(s.database().recoveredFromCorruption()));
            assertTrue(s.projects.all(true).isEmpty());
        }
    }

    @Test
    void newerSchemaIsRefused(@TempDir Path dir) {
        Path f = dir.resolve("flowcue.db");
        try (DataStore a = DataStore.open(f)) {
            a.database().tx(c -> c.createStatement().executeUpdate("UPDATE schema_version SET version = 99"));
        }
        DatabaseException e = assertThrows(DatabaseException.class, () -> DataStore.open(f));
        assertTrue(e.getMessage().contains("newer"));
    }

    @Test
    void splitStatementsIgnoresComments() {
        assertEquals(2, Database.splitStatements("-- c\nCREATE TABLE a (x);\n\nCREATE TABLE b (y);\n").size());
    }
}
