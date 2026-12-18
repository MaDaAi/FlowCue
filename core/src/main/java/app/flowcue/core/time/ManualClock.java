package app.flowcue.core.time;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

/** Deterministic clock for tests and simulations. Monotonic and wall time can be moved independently. */
public final class ManualClock implements Clock {
    private long nanos;
    private Instant wall;
    private final ZoneId zone;

    public ManualClock(Instant start) {
        this(start, ZoneId.of("UTC"));
    }

    public ManualClock(Instant start, ZoneId zone) {
        this.wall = start;
        this.zone = zone;
        this.nanos = 1_000_000_000L;
    }

    /** Advances both monotonic and wall time, as normal time passing does. */
    public synchronized void advance(Duration d) {
        nanos += d.toNanos();
        wall = wall.plus(d);
    }

    /** Moves only the wall clock, simulating a user or NTP clock change. */
    public synchronized void shiftWall(Duration d) {
        wall = wall.plus(d);
    }

    @Override
    public synchronized long nanoTime() {
        return nanos;
    }

    @Override
    public synchronized Instant now() {
        return wall;
    }

    @Override
    public ZoneId zone() {
        return zone;
    }
}
