package app.flowcue.core.model;

import java.time.Instant;
import java.time.LocalDate;

/**
 * @param estimateMinutes optional estimated focus time
 * @param focusMillis     actual focus time recorded against the task (derived, read-only)
 */
public record TaskItem(long id, String title, String notes, TaskPriority priority, LocalDate dueDate,
                       Integer estimateMinutes, Long projectId, boolean completed, Instant createdAt,
                       Instant completedAt, long focusMillis) {
    public TaskItem {
        title = Validation.requireName(title, "Task title", 200);
        notes = Validation.optionalText(notes, 2000);
        if (priority == null) {
            priority = TaskPriority.NORMAL;
        }
        if (estimateMinutes != null && (estimateMinutes < 0 || estimateMinutes > 100_000)) {
            throw new IllegalArgumentException("Estimate out of range");
        }
    }

    public TaskItem withCompleted(boolean done, Instant when) {
        return new TaskItem(id, title, notes, priority, dueDate, estimateMinutes, projectId, done,
                createdAt, done ? when : null, focusMillis);
    }

    @Override
    public String toString() {
        return title;
    }
}
