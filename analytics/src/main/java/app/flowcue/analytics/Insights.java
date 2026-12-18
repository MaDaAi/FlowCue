package app.flowcue.analytics;

import java.time.LocalDate;
import java.util.Map;

/**
 * Aggregates over recorded sessions in a date range. All figures are recorded session time; they
 * are not a measurement of attention or productivity.
 */
public record Insights(LocalDate from,
                       LocalDate toExclusive,
                       long totalFocusMillis,
                       long totalBreakMillis,
                       int sessions,
                       int completedSessions,
                       long averageSessionMillis,
                       long longestSessionMillis,
                       Map<LocalDate, Long> focusByDay,
                       Map<LocalDate, Long> focusByWeek,
                       Map<String, Long> focusByMonth,
                       Map<String, Long> focusByProject,
                       Map<String, Long> focusByTask,
                       Map<String, Long> focusByProfile) {

    public double completionRate() {
        return sessions == 0 ? 0 : (double) completedSessions / sessions;
    }
}
