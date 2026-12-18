package app.flowcue.core.schedule;

import app.flowcue.core.model.FocusSchedule;
import org.junit.jupiter.api.Test;

import java.time.*;
import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.*;

class ScheduleCalculatorTest {
    static final ZoneId NY = ZoneId.of("America/New_York");

    FocusSchedule weekdayEvening() {
        return new FocusSchedule(1, "Study", EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY),
                LocalTime.of(19, 0), LocalTime.of(21, 0), null, true, false, true);
    }

    @Test
    void nextOccurrenceSkipsWeekend() {
        Instant sat = ZonedDateTime.of(2026, 3, 7, 12, 0, 0, 0, NY).toInstant();
        var o = ScheduleCalculator.next(weekdayEvening(), sat, NY).orElseThrow();
        assertEquals(DayOfWeek.MONDAY, o.start().getDayOfWeek());
        assertEquals(LocalTime.of(19, 0), o.start().toLocalTime());
    }

    @Test
    void activeDuringWindow() {
        Instant t = ZonedDateTime.of(2026, 3, 4, 20, 0, 0, 0, NY).toInstant();
        assertTrue(ScheduleCalculator.activeAt(weekdayEvening(), t, NY).isPresent());
        Instant after = ZonedDateTime.of(2026, 3, 4, 21, 0, 0, 0, NY).toInstant();
        assertTrue(ScheduleCalculator.activeAt(weekdayEvening(), after, NY).isEmpty());
    }

    @Test
    void crossesMidnight() {
        FocusSchedule late = new FocusSchedule(2, "Late", EnumSet.of(DayOfWeek.FRIDAY), LocalTime.of(23, 0),
                LocalTime.of(1, 0), null, true, false, true);
        Instant satEarly = ZonedDateTime.of(2026, 3, 7, 0, 30, 0, 0, NY).toInstant();
        assertTrue(ScheduleCalculator.activeAt(late, satEarly, NY).isPresent());
    }

    @Test
    void dstSpringForwardGapShiftsStart() {
        // 2026-03-08 02:00 does not exist in New York
        FocusSchedule s = new FocusSchedule(3, "Gap", EnumSet.of(DayOfWeek.SUNDAY), LocalTime.of(2, 30),
                LocalTime.of(4, 0), null, true, false, true);
        var o = ScheduleCalculator.occurrenceOn(s, LocalDate.of(2026, 3, 8), NY).orElseThrow();
        assertEquals(LocalTime.of(3, 30), o.start().toLocalTime());
        assertTrue(o.end().isAfter(o.start()));
    }

    @Test
    void dstFallBackKeepsDuration() {
        FocusSchedule s = new FocusSchedule(4, "Fall", EnumSet.of(DayOfWeek.SUNDAY), LocalTime.of(0, 30),
                LocalTime.of(3, 0), null, true, false, true);
        var o = ScheduleCalculator.occurrenceOn(s, LocalDate.of(2026, 11, 1), NY).orElseThrow();
        assertEquals(Duration.ofMinutes(210), Duration.between(o.start(), o.end()));
    }

    @Test
    void disabledNeverFires() {
        FocusSchedule s = new FocusSchedule(5, "Off", EnumSet.allOf(DayOfWeek.class), LocalTime.of(0, 0),
                LocalTime.of(23, 59), null, true, false, false);
        assertTrue(ScheduleCalculator.next(s, Instant.now(), NY).isEmpty());
        assertTrue(ScheduleCalculator.activeAt(s, Instant.now(), NY).isEmpty());
    }

    @Test
    void validation() {
        assertThrows(IllegalArgumentException.class, () -> new FocusSchedule(0, "x", EnumSet.noneOf(DayOfWeek.class),
                LocalTime.NOON, LocalTime.MIDNIGHT, null, true, false, true));
        assertThrows(IllegalArgumentException.class, () -> new FocusSchedule(0, "x", EnumSet.of(DayOfWeek.MONDAY),
                LocalTime.NOON, LocalTime.NOON, null, true, false, true));
    }
}
