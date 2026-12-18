package app.flowcue.core.schedule;

import app.flowcue.core.model.FocusSchedule;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.Optional;

/**
 * Computes schedule occurrences in a given zone. Uses {@link ZonedDateTime#of} so a start time that
 * falls into a daylight-saving gap is shifted forward and an ambiguous time uses the earlier offset.
 */
public final class ScheduleCalculator {
    private ScheduleCalculator() {
    }

    public record Occurrence(FocusSchedule schedule, ZonedDateTime start, ZonedDateTime end) {
        public boolean contains(Instant t) {
            return !t.isBefore(start.toInstant()) && t.isBefore(end.toInstant());
        }
    }

    /** Occurrence of the schedule that starts on the given local date, if that weekday is selected. */
    public static Optional<Occurrence> occurrenceOn(FocusSchedule s, LocalDate date, ZoneId zone) {
        if (!s.days().contains(date.getDayOfWeek())) {
            return Optional.empty();
        }
        ZonedDateTime start = ZonedDateTime.of(LocalDateTime.of(date, s.start()), zone);
        LocalDate endDate = s.crossesMidnight() ? date.plusDays(1) : date;
        ZonedDateTime end = ZonedDateTime.of(LocalDateTime.of(endDate, s.end()), zone);
        if (!end.isAfter(start)) {
            end = start.plusMinutes(1);
        }
        return Optional.of(new Occurrence(s, start, end));
    }

    /** The occurrence active at {@code now}, if any. */
    public static Optional<Occurrence> activeAt(FocusSchedule s, Instant now, ZoneId zone) {
        if (!s.enabled()) {
            return Optional.empty();
        }
        LocalDate today = now.atZone(zone).toLocalDate();
        for (LocalDate d : new LocalDate[]{today.minusDays(1), today}) {
            Optional<Occurrence> o = occurrenceOn(s, d, zone);
            if (o.isPresent() && o.get().contains(now)) {
                return o;
            }
        }
        return Optional.empty();
    }

    /** Next occurrence starting strictly after {@code now}, within the next 8 days. */
    public static Optional<Occurrence> next(FocusSchedule s, Instant now, ZoneId zone) {
        if (!s.enabled()) {
            return Optional.empty();
        }
        LocalDate today = now.atZone(zone).toLocalDate();
        for (int i = 0; i <= 8; i++) {
            Optional<Occurrence> o = occurrenceOn(s, today.plusDays(i), zone);
            if (o.isPresent() && o.get().start().toInstant().isAfter(now)) {
                return o;
            }
        }
        return Optional.empty();
    }

    public static Optional<Occurrence> nextOf(Collection<FocusSchedule> all, Instant now, ZoneId zone) {
        return all.stream().map(s -> next(s, now, zone)).flatMap(Optional::stream)
                .min(Comparator.comparing(Occurrence::start));
    }
}
