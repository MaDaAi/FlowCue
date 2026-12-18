package app.flowcue.core.model;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.Set;

/**
 * Recurring focus period in the user's local time zone.
 *
 * @param autoStart start focus automatically (only when explicitly enabled); otherwise remind
 */
public record FocusSchedule(long id, String name, Set<DayOfWeek> days, LocalTime start, LocalTime end,
                            Long profileId, boolean remind, boolean autoStart, boolean enabled) {
    public FocusSchedule {
        name = Validation.requireName(name, "Schedule name", 80);
        if (days == null || days.isEmpty()) {
            throw new IllegalArgumentException("Pick at least one day");
        }
        days = Set.copyOf(EnumSet.copyOf(days));
        if (start == null || end == null) {
            throw new IllegalArgumentException("Start and end time required");
        }
        if (start.equals(end)) {
            throw new IllegalArgumentException("Start and end must differ");
        }
    }

    /** True when the period runs past midnight (e.g. 22:00-01:00). */
    public boolean crossesMidnight() {
        return end.isBefore(start);
    }
}
