package app.flowcue.analytics;

import app.flowcue.core.focus.SessionRecord;
import app.flowcue.core.focus.SessionStatus;
import app.flowcue.core.model.FocusGoal;
import app.flowcue.core.model.FocusProfile;
import app.flowcue.core.model.Project;
import app.flowcue.core.model.TaskItem;
import app.flowcue.persistence.DataStore;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Computes insights from stored sessions only. Never invents data. */
public final class InsightsService {
    private final DataStore store;
    private final ZoneId zone;

    public InsightsService(DataStore store, ZoneId zone) {
        this.store = store;
        this.zone = zone;
    }

    public Insights between(LocalDate from, LocalDate toExclusive) {
        Instant a = from.atStartOfDay(zone).toInstant();
        Instant b = toExclusive.atStartOfDay(zone).toInstant();
        return compute(store.sessions.findBetween(a, b), from, toExclusive);
    }

    public Insights compute(List<SessionRecord> sessions, LocalDate from, LocalDate toExclusive) {
        Map<Long, String> projects = store.projects.all(true).stream()
                .collect(Collectors.toMap(Project::id, Project::name));
        Map<Long, String> tasks = store.tasks.all(true).stream()
                .collect(Collectors.toMap(TaskItem::id, TaskItem::title));
        Map<Long, String> profiles = store.profiles.all().stream()
                .collect(Collectors.toMap(FocusProfile::id, FocusProfile::name));
        return aggregate(sessions, from, toExclusive, zone, projects::get, tasks::get, profiles::get);
    }

    static Insights aggregate(List<SessionRecord> sessions, LocalDate from, LocalDate toExclusive, ZoneId zone,
                              Function<Long, String> projectName, Function<Long, String> taskName,
                              Function<Long, String> profileName) {
        Map<LocalDate, Long> byDay = new TreeMap<>();
        for (LocalDate d = from; d.isBefore(toExclusive); d = d.plusDays(1)) {
            byDay.put(d, 0L);
        }
        Map<LocalDate, Long> byWeek = new TreeMap<>();
        Map<String, Long> byMonth = new TreeMap<>();
        Map<String, Long> byProject = new TreeMap<>();
        Map<String, Long> byTask = new TreeMap<>();
        Map<String, Long> byProfile = new TreeMap<>();
        long focus = 0, brk = 0, longest = 0;
        int completed = 0;
        for (SessionRecord s : sessions) {
            LocalDate day = s.startedAt().atZone(zone).toLocalDate();
            if (day.isBefore(from) || !day.isBefore(toExclusive)) {
                continue;
            }
            long f = s.focusMillis();
            focus += f;
            brk += s.breakMillis();
            longest = Math.max(longest, f);
            if (s.status() == SessionStatus.COMPLETED) {
                completed++;
            }
            byDay.merge(day, f, Long::sum);
            byWeek.merge(day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), f, Long::sum);
            byMonth.merge(day.getYear() + "-" + String.format("%02d", day.getMonthValue()), f, Long::sum);
            byProject.merge(label(projectName, s.projectId(), "No project"), f, Long::sum);
            if (s.taskId() != null) {
                byTask.merge(label(taskName, s.taskId(), "Deleted task"), f, Long::sum);
            }
            byProfile.merge(label(profileName, s.profileId(), "No profile"), f, Long::sum);
        }
        int count = (int) sessions.stream().filter(s -> {
            LocalDate d = s.startedAt().atZone(zone).toLocalDate();
            return !d.isBefore(from) && d.isBefore(toExclusive);
        }).count();
        return new Insights(from, toExclusive, focus, brk, count, completed, count == 0 ? 0 : focus / count, longest,
                byDay, byWeek, byMonth, byProject, byTask, byProfile);
    }

    private static String label(Function<Long, String> f, Long id, String none) {
        if (id == null) {
            return none;
        }
        String s = f.apply(id);
        return s == null ? none : s;
    }

    /** Focus minutes per day for the heatmap, for the 53 weeks ending today. */
    public Map<LocalDate, Long> heatmap(LocalDate today) {
        LocalDate start = today.minusWeeks(52).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return between(start, today.plusDays(1)).focusByDay();
    }

    // ------------------------------------------------------------------ goals

    public record GoalProgress(FocusGoal goal, long current, long target, String label) {
        public double fraction() {
            return target == 0 ? 0 : Math.min(1.0, (double) current / target);
        }
    }

    public List<GoalProgress> goalProgress(LocalDate today) {
        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        Insights day = between(today, today.plusDays(1));
        Insights week = between(weekStart, weekStart.plusDays(7));
        Map<Long, String> projectNames = store.projects.all(true).stream()
                .collect(Collectors.toMap(Project::id, Project::name));
        return store.goals.all().stream().filter(FocusGoal::enabled).map(g -> switch (g.type()) {
            case DAILY_FOCUS_MINUTES -> new GoalProgress(g, day.totalFocusMillis() / 60_000, g.target(),
                    "Focus today");
            case DAILY_SESSIONS -> new GoalProgress(g, day.sessions(), g.target(), "Sessions today");
            case WEEKLY_FOCUS_MINUTES -> new GoalProgress(g, week.totalFocusMillis() / 60_000, g.target(),
                    "Focus this week");
            case PROJECT_WEEKLY_MINUTES -> {
                String name = projectNames.getOrDefault(g.projectId(), "Deleted project");
                long ms = week.focusByProject().getOrDefault(name, 0L);
                yield new GoalProgress(g, ms / 60_000, g.target(), name + " this week");
            }
        }).toList();
    }
}
