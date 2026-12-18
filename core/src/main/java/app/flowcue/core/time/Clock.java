package app.flowcue.core.time;

import java.time.Instant;
import java.time.ZoneId;

/**
 * Time source used by the focus engine. Elapsed time is always measured with the monotonic
 * {@link #nanoTime()} so wall-clock changes cannot corrupt focus totals; wall time is only used
 * for timestamps that are persisted and shown to the user.
 */
public interface Clock {
    long nanoTime();

    Instant now();

    default ZoneId zone() {
        return ZoneId.systemDefault();
    }
}
