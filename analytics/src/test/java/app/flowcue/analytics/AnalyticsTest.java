package app.flowcue.analytics;

import app.flowcue.core.focus.SessionConfig;
import app.flowcue.core.focus.SessionMode;
import app.flowcue.core.focus.SessionRecord;
import app.flowcue.core.focus.SessionStatus;
import app.flowcue.core.model.*;
import app.flowcue.persistence.DataStore;
import app.flowcue.persistence.Database;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AnalyticsTest {
    static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    DataStore store;
    InsightsService insights;
    Project math;
    TaskItem pset;

    @BeforeEach
    void setUp() {
        store = new DataStore(Database.inMemory());
        store.profiles.seedDefaults();
        insights = new InsightsService(store, ZONE);
        math = store.projects.save(new Project(0, "Math", null, null, false, null));
        pset = store.tasks.save(new TaskItem(0, "Problem set", null, null, null, 60, math.id(), false, null, null, 0));
    }

    @AfterEach
    void tearDown() {
        store.close();
    }

    void session(LocalDateTime localStart, int focusMin, int breakMin, SessionStatus status, Long project, Long task) {
        Instant start = localStart.atZone(ZONE).toInstant();
        long id = store.sessions.createSession(start, SessionConfig.openEnded().withTask(task, project));
        store.sessions.finishSession(new SessionRecord(id, start, start.plusSeconds((focusMin + breakMin) * 60L),
                focusMin * 60_000L, breakMin * 60_000L, breakMin > 0 ? 1 : 0, SessionMode.OPEN_ENDED, status,
                null, task, project, null));
    }

    @Test
    void aggregatesByDayProjectTaskAndCompletion() {
        session(LocalDateTime.of(2026, 3, 2, 9, 0), 50, 10, SessionStatus.COMPLETED, math.id(), pset.id());
        session(LocalDateTime.of(2026, 3, 2, 14, 0), 30, 0, SessionStatus.ENDED_EARLY, null, null);
        session(LocalDateTime.of(2026, 3, 4, 23, 30), 90, 5, SessionStatus.COMPLETED, math.id(), null);
        session(LocalDateTime.of(2026, 3, 9, 10, 0), 20, 0, SessionStatus.COMPLETED, null, null); // outside range

        Insights i = insights.between(LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 9));
        assertEquals(3, i.sessions());
        assertEquals(170 * 60_000L, i.totalFocusMillis());
        assertEquals(15 * 60_000L, i.totalBreakMillis());
        assertEquals(90 * 60_000L, i.longestSessionMillis());
        assertEquals(2.0 / 3, i.completionRate(), 1e-9);
        assertEquals(80 * 60_000L, i.focusByDay().get(LocalDate.of(2026, 3, 2)));
        assertEquals(0L, i.focusByDay().get(LocalDate.of(2026, 3, 3)), "empty days are present with zero");
        assertEquals(90 * 60_000L, i.focusByDay().get(LocalDate.of(2026, 3, 4)), "local day, not UTC day");
        assertEquals(7, i.focusByDay().size());
        assertEquals(140 * 60_000L, i.focusByProject().get("Math"));
        assertEquals(30 * 60_000L, i.focusByProject().get("No project"));
        assertEquals(50 * 60_000L, i.focusByTask().get("Problem set"));
        assertEquals(170 * 60_000L, i.focusByWeek().get(LocalDate.of(2026, 3, 2)));
        assertEquals(170 * 60_000L, i.focusByMonth().get("2026-03"));
    }

    @Test
    void emptyRangeIsZeroNotFabricated() {
        Insights i = insights.between(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 8));
        assertEquals(0, i.sessions());
        assertEquals(0, i.totalFocusMillis());
        assertEquals(0, i.completionRate());
        assertTrue(i.focusByDay().values().stream().allMatch(v -> v == 0));
    }

    @Test
    void goalProgress() {
        LocalDate today = LocalDate.of(2026, 3, 4);
        session(today.atTime(9, 0), 60, 0, SessionStatus.COMPLETED, math.id(), null);
        session(today.minusDays(1).atTime(9, 0), 30, 0, SessionStatus.COMPLETED, null, null);
        store.goals.save(new FocusGoal(0, GoalType.DAILY_FOCUS_MINUTES, 120, null, true));
        store.goals.save(new FocusGoal(0, GoalType.WEEKLY_FOCUS_MINUTES, 600, null, true));
        store.goals.save(new FocusGoal(0, GoalType.PROJECT_WEEKLY_MINUTES, 300, math.id(), true));
        store.goals.save(new FocusGoal(0, GoalType.DAILY_SESSIONS, 3, null, false));
        var p = insights.goalProgress(today);
        assertEquals(3, p.size(), "disabled goals are hidden");
        assertEquals(60, p.get(0).current());
        assertEquals(0.5, p.get(0).fraction(), 1e-9);
        assertEquals(90, p.get(1).current());
        assertEquals(60, p.get(2).current());
    }

    @Test
    void csvExportIsSafe(@TempDir Path dir) throws Exception {
        Project evil = store.projects.save(new Project(0, "=HYPERLINK(\"http://x\")", null, null, false, null));
        session(LocalDateTime.of(2026, 3, 2, 9, 0), 50, 10, SessionStatus.COMPLETED, evil.id(), null);
        Path f = dir.resolve("s.csv");
        new DataExporter(store, ZONE).exportSessionsCsv(f);
        List<String> lines = Files.readAllLines(f);
        assertEquals(2, lines.size());
        assertTrue(lines.get(1).contains("\"'=HYPERLINK(\"\"http://x\"\")\""), lines.get(1));
        assertTrue(lines.get(1).contains("2026-03-02T09:00"));
        assertTrue(lines.get(1).contains(",50.00,10.00,"));
        assertEquals("-5", DataExporter.csv("-5"), "numbers untouched");
    }

    @Test
    void jsonExportContainsEverythingButSecrets(@TempDir Path dir) throws Exception {
        session(LocalDateTime.of(2026, 3, 2, 9, 0), 50, 10, SessionStatus.COMPLETED, math.id(), pset.id());
        store.rules.save(new DistractionRule(0, RuleKind.APP, "discord.exe", null, false, true, null));
        Path f = dir.resolve("all.json");
        new DataExporter(store, ZONE).exportAllJson(f);
        JsonNode n = new ObjectMapper().readTree(f.toFile());
        assertEquals(1, n.get("sessions").size());
        assertEquals(1, n.get("tasks").size());
        assertEquals(1, n.get("distractionRules").size());
        assertEquals(7, n.get("profiles").size());
        String text = Files.readString(f).toLowerCase();
        assertFalse(text.contains("token"));
    }

    @Test
    void rulesRoundTripAndRejectsBadFiles(@TempDir Path dir) throws Exception {
        store.rules.save(new DistractionRule(0, RuleKind.WEBSITE, "youtube shorts", "Shorts", false, true, null));
        Path f = dir.resolve("rules.json");
        new DataExporter(store, ZONE).exportRules(f);
        List<DistractionRule> parsed = DataExporter.parseRules(f);
        assertEquals(1, parsed.size());
        assertEquals("youtube shorts", parsed.get(0).pattern());

        Path bad = dir.resolve("bad.json");
        Files.writeString(bad, "{\"format\":\"flowcue-rules\",\"rules\":[{\"kind\":\"NUKE\",\"pattern\":\"x\"}]}");
        assertThrows(java.io.IOException.class, () -> DataExporter.parseRules(bad));
        Files.writeString(bad, "{\"format\":\"other\"}");
        assertThrows(java.io.IOException.class, () -> DataExporter.parseRules(bad));
    }

    @Test
    void pythonPayloadShape() {
        session(LocalDateTime.of(2026, 3, 2, 9, 0), 50, 10, SessionStatus.COMPLETED, math.id(), pset.id());
        JsonNode p = new DataExporter(store, ZONE).pythonPayload(store.sessions.all(), "t");
        assertEquals("Europe/Berlin", p.get("zone").asText());
        assertEquals("Math", p.get("sessions").get(0).get("project").asText());
        assertEquals("2026-03-02T09:00", p.get("sessions").get(0).get("startedLocal").asText());
    }
}
