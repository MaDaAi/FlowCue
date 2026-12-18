package app.flowcue.core.focus;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** In-memory SessionStore for tests. */
final class RecordingStore implements SessionStore {
    final List<SessionRecord> finished = new ArrayList<>();
    final List<BreakRecord> breaks = new ArrayList<>();
    ActiveCheckpoint checkpoint;
    long nextId = 1;
    int created;
    boolean failAll;

    @Override
    public long createSession(Instant startedAt, SessionConfig config) {
        if (failAll) {
            throw new IllegalStateException("db down");
        }
        created++;
        return nextId++;
    }

    @Override
    public void saveBreak(BreakRecord record) {
        if (failAll) {
            throw new IllegalStateException("db down");
        }
        breaks.add(record);
    }

    @Override
    public void saveCheckpoint(ActiveCheckpoint cp) {
        if (failAll) {
            throw new IllegalStateException("db down");
        }
        checkpoint = cp;
    }

    @Override
    public Optional<ActiveCheckpoint> loadCheckpoint() {
        return Optional.ofNullable(checkpoint);
    }

    @Override
    public void clearCheckpoint() {
        checkpoint = null;
    }

    @Override
    public void finishSession(SessionRecord record) {
        if (failAll) {
            throw new IllegalStateException("db down");
        }
        finished.add(record);
    }
}
