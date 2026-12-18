package app.flowcue.core.focus;

import java.time.Instant;
import java.util.Optional;

/** Persistence port used by {@link FocusEngine}. Implemented by the persistence module. */
public interface SessionStore {
    long createSession(Instant startedAt, SessionConfig config);

    void saveBreak(BreakRecord record);

    void saveCheckpoint(ActiveCheckpoint checkpoint);

    Optional<ActiveCheckpoint> loadCheckpoint();

    void clearCheckpoint();

    void finishSession(SessionRecord record);

    /** No-op store, used when persistence is unavailable so focusing still works. */
    SessionStore NONE = new SessionStore() {
        private long next = 1;

        @Override
        public synchronized long createSession(Instant startedAt, SessionConfig config) {
            return next++;
        }

        @Override
        public void saveBreak(BreakRecord record) {
        }

        @Override
        public void saveCheckpoint(ActiveCheckpoint checkpoint) {
        }

        @Override
        public Optional<ActiveCheckpoint> loadCheckpoint() {
            return Optional.empty();
        }

        @Override
        public void clearCheckpoint() {
        }

        @Override
        public void finishSession(SessionRecord record) {
        }
    };
}
