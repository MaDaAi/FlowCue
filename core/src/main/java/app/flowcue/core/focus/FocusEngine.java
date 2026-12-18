package app.flowcue.core.focus;

import app.flowcue.core.focus.FocusEvent.Reason;
import app.flowcue.core.time.Clock;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Centralized, deterministic focus state machine.
 *
 * <p>Allowed transitions:
 * <pre>
 *   OFF   --lockIn-------> FOCUS
 *   FOCUS --takeBreak----> BREAK
 *   BREAK --resumeFocus--> FOCUS
 *   FOCUS --endSession---> OFF
 *   BREAK --endSession---> OFF
 * </pre>
 * Every other request either is a documented no-op (e.g. {@code lockIn} while focusing) or throws
 * {@link InvalidTransitionException}.
 *
 * <p>Time is measured with the monotonic clock, in segments. {@link #tick()} must be called
 * regularly (about once a second) by the host; it detects suspension (sleep/hibernation) as an
 * unexpectedly large monotonic gap between ticks and applies the configured {@link SleepBehavior}.
 * A missed tick never corrupts totals: elapsed time is derived from segment start times, not from
 * counting ticks.
 *
 * <p>All public methods are thread-safe. Listeners are invoked after the internal lock is released.
 */
public final class FocusEngine {
    private static final Logger LOG = Logger.getLogger(FocusEngine.class.getName());
    private static final long CHECKPOINT_INTERVAL_NANOS = Duration.ofSeconds(15).toNanos();

    private final Clock clock;
    private final SessionStore store;
    private final List<FocusListener> listeners = new CopyOnWriteArrayList<>();
    private final List<FocusEvent> pending = new ArrayList<>();

    private volatile SleepBehavior sleepBehavior = SleepBehavior.PAUSE;
    private volatile Duration suspensionThreshold = Duration.ofSeconds(30);

    // ---- session state (guarded by this) ----
    private FocusState state = FocusState.OFF;
    private SessionConfig config;
    private long sessionId = -1;
    private Instant sessionStart;
    private long focusAccum;          // nanos of closed focus segments
    private long breakAccum;          // nanos of closed break segments
    private long segStart;            // nano time the current segment started
    private long segExcluded;         // nanos excluded from the current segment (sleep)
    private Instant segStartWall;
    private Duration breakPlanned;    // null = unlimited
    private int breakCount;
    private int completedBlocks;
    private long blockStartFocus;     // focus nanos at the start of the current pomodoro block
    private boolean targetHandled;
    private boolean breakTimeUpHandled;
    private long lastTickNano;
    private Instant lastTickWall;
    private long lastCheckpointNano;

    public FocusEngine(Clock clock, SessionStore store) {
        this.clock = Objects.requireNonNull(clock);
        this.store = Objects.requireNonNull(store);
    }

    public void addListener(FocusListener l) {
        listeners.add(Objects.requireNonNull(l));
    }

    public void removeListener(FocusListener l) {
        listeners.remove(l);
    }

    public void setSleepBehavior(SleepBehavior behavior) {
        this.sleepBehavior = Objects.requireNonNull(behavior);
    }

    public SleepBehavior sleepBehavior() {
        return sleepBehavior;
    }

    public void setSuspensionThreshold(Duration threshold) {
        if (threshold.compareTo(Duration.ofSeconds(5)) < 0) {
            throw new IllegalArgumentException("threshold too small");
        }
        this.suspensionThreshold = threshold;
    }

    // ------------------------------------------------------------------ commands

    /**
     * Starts a session (from OFF) or resumes focus (from BREAK).
     *
     * @return false if focus was already active (duplicate request, no-op)
     */
    public boolean lockIn(SessionConfig cfg) {
        List<FocusEvent> events;
        boolean changed;
        synchronized (this) {
            switch (state) {
                case FOCUS -> changed = false;
                case BREAK -> {
                    doResumeFocus(Reason.USER);
                    changed = true;
                }
                default -> {
                    doStart(cfg == null ? SessionConfig.openEnded() : cfg, Reason.USER);
                    changed = true;
                }
            }
            events = drain();
        }
        fire(events);
        return changed;
    }

    /** @param planned break length, or null for an unlimited break */
    public void takeBreak(Duration planned) {
        List<FocusEvent> events;
        synchronized (this) {
            if (state != FocusState.FOCUS) {
                throw new InvalidTransitionException(state, "take a break");
            }
            validateBreak(planned);
            doTakeBreak(planned, Reason.USER);
            events = drain();
        }
        fire(events);
    }

    public void resumeFocus() {
        List<FocusEvent> events;
        synchronized (this) {
            if (state != FocusState.BREAK) {
                throw new InvalidTransitionException(state, "resume focus");
            }
            doResumeFocus(Reason.USER);
            events = drain();
        }
        fire(events);
    }

    /** Adds time to a timed break. Converting an unlimited break is not possible by extension. */
    public void extendBreak(Duration extra) {
        synchronized (this) {
            if (state != FocusState.BREAK) {
                throw new InvalidTransitionException(state, "extend a break");
            }
            if (extra == null || extra.isNegative() || extra.isZero()) {
                throw new IllegalArgumentException("extension must be positive");
            }
            if (breakPlanned != null) {
                breakPlanned = breakPlanned.plus(extra);
                breakTimeUpHandled = false;
            }
            checkpoint(true);
        }
    }

    /** Changes the length of the current break; null makes it unlimited. */
    public void changeBreakDuration(Duration planned) {
        synchronized (this) {
            if (state != FocusState.BREAK) {
                throw new InvalidTransitionException(state, "change the break");
            }
            validateBreak(planned);
            breakPlanned = planned;
            breakTimeUpHandled = false;
            checkpoint(true);
        }
    }

    /** Ends the session and returns its summary. */
    public SessionSummary endSession() {
        List<FocusEvent> events;
        SessionSummary summary;
        synchronized (this) {
            if (state == FocusState.OFF) {
                throw new InvalidTransitionException(state, "end the session");
            }
            summary = doEnd(null, Reason.USER);
            events = drain();
        }
        fire(events);
        return summary;
    }

    /** Associates the running session with a task/project (e.g. chosen after Lock In). */
    public void attachTask(Long taskId, Long projectId) {
        synchronized (this) {
            if (state != FocusState.OFF && config != null) {
                config = config.withTask(taskId, projectId);
                checkpoint(true);
            }
        }
    }

    /**
     * Advances timers. Safe to call at any rate; intended for roughly once per second.
     */
    public void tick() {
        List<FocusEvent> events;
        synchronized (this) {
            if (state == FocusState.OFF) {
                return;
            }
            long nowNano = clock.nanoTime();
            Instant nowWall = clock.now();
            long nanoGap = nowNano - lastTickNano;
            long wallGap = Duration.between(lastTickWall, nowWall).toNanos();
            long threshold = suspensionThreshold.toNanos();
            lastTickNano = nowNano;
            lastTickWall = nowWall;

            if (nanoGap > threshold) {
                handleSuspension(Duration.ofNanos(nanoGap));
            } else if (Math.abs(wallGap - nanoGap) > threshold) {
                // Wall clock jumped (manual change, NTP, time zone) - elapsed time is unaffected.
                pending.add(new FocusEvent.WallClockJump(Duration.ofNanos(wallGap - nanoGap)));
            }

            if (state == FocusState.FOCUS) {
                checkFocusTarget();
            } else if (state == FocusState.BREAK) {
                checkBreakTarget();
            }
            if (state != FocusState.OFF) {
                checkpoint(false);
            }
            events = drain();
        }
        fire(events);
    }

    /** Writes a recovery checkpoint now (e.g. before the app quits). */
    public void flush() {
        synchronized (this) {
            if (state != FocusState.OFF) {
                checkpoint(true);
            }
        }
    }

    // ------------------------------------------------------------------ recovery

    public Optional<ActiveCheckpoint> pendingRecovery() {
        try {
            return store.loadCheckpoint();
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not read recovery checkpoint", e);
            return Optional.empty();
        }
    }

    /** Restores an interrupted session in the state it was checkpointed in. */
    public void recover(ActiveCheckpoint cp) {
        List<FocusEvent> events;
        synchronized (this) {
            if (state != FocusState.OFF) {
                throw new InvalidTransitionException(state, "recover a session");
            }
            if (cp.state() == FocusState.OFF) {
                throw new IllegalArgumentException("checkpoint is not active");
            }
            long now = clock.nanoTime();
            sessionId = cp.sessionId();
            config = cp.config() == null ? SessionConfig.openEnded() : cp.config();
            sessionStart = cp.startedAt();
            focusAccum = Duration.ofMillis(cp.focusMillis()).toNanos();
            breakAccum = Duration.ofMillis(cp.breakMillis()).toNanos();
            breakCount = cp.breakCount();
            completedBlocks = cp.completedBlocks();
            blockStartFocus = Duration.ofMillis(cp.blockStartFocusMillis()).toNanos();
            targetHandled = false;
            breakTimeUpHandled = false;
            lastTickNano = now;
            lastTickWall = clock.now();
            if (cp.state() == FocusState.BREAK) {
                Long planned = cp.breakPlannedMillis();
                breakPlanned = planned == null ? null
                        : Duration.ofMillis(Math.max(0, planned - cp.currentBreakMillis()));
                // The checkpoint's break total already includes the interrupted part of this break,
                // and its break count already includes this break: the new segment continues it.
                startSegment(now);
            } else {
                breakPlanned = null;
                startSegment(now);
            }
            FocusState from = state;
            state = cp.state();
            pending.add(new FocusEvent.StateChanged(from, state, Reason.RECOVERY));
            checkpoint(true);
            events = drain();
        }
        fire(events);
    }

    /** Finalizes an interrupted session from its checkpoint without resuming it. */
    public SessionRecord discardRecovery(ActiveCheckpoint cp) {
        SessionRecord rec = new SessionRecord(cp.sessionId(), cp.startedAt(), cp.savedAt(),
                cp.focusMillis(), cp.breakMillis(), cp.breakCount(),
                cp.config() == null ? SessionMode.OPEN_ENDED : cp.config().mode(),
                SessionStatus.INTERRUPTED,
                cp.config() == null ? null : cp.config().profileId(),
                cp.config() == null ? null : cp.config().taskId(),
                cp.config() == null ? null : cp.config().projectId(),
                cp.config() == null ? null : cp.config().intention());
        try {
            store.finishSession(rec);
            store.clearCheckpoint();
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not finalize interrupted session", e);
        }
        return rec;
    }

    // ------------------------------------------------------------------ queries

    public synchronized FocusState state() {
        return state;
    }

    public synchronized FocusSnapshot snapshot() {
        if (state == FocusState.OFF) {
            return FocusSnapshot.off();
        }
        long now = clock.nanoTime();
        long seg = segmentElapsed(now);
        long focus = focusAccum + (state == FocusState.FOCUS ? seg : 0);
        long brk = breakAccum + (state == FocusState.BREAK ? seg : 0);
        long currentBreak = state == FocusState.BREAK ? seg : 0;
        Duration target = currentFocusTarget();
        long block = config.mode() == SessionMode.POMODORO ? focus - blockStartFocus : focus;
        return new FocusSnapshot(state, sessionId, sessionStart, Duration.ofNanos(focus), Duration.ofNanos(brk),
                Duration.ofNanos(currentBreak), state == FocusState.BREAK ? breakPlanned : null,
                target, Duration.ofNanos(Math.max(0, block)), completedBlocks, breakCount, config);
    }

    // ------------------------------------------------------------------ internals

    private void doStart(SessionConfig cfg, Reason reason) {
        long now = clock.nanoTime();
        Instant wall = clock.now();
        long id;
        try {
            id = store.createSession(wall, cfg);
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not create session record; continuing unsaved", e);
            pending.add(new FocusEvent.PersistenceFailed("create session", e));
            id = -System.currentTimeMillis();
        }
        sessionId = id;
        config = cfg;
        sessionStart = wall;
        focusAccum = 0;
        breakAccum = 0;
        breakCount = 0;
        completedBlocks = 0;
        blockStartFocus = 0;
        breakPlanned = null;
        targetHandled = false;
        breakTimeUpHandled = false;
        lastTickNano = now;
        lastTickWall = wall;
        startSegment(now);
        FocusState from = state;
        state = FocusState.FOCUS;
        pending.add(new FocusEvent.StateChanged(from, FocusState.FOCUS, reason));
        checkpoint(true);
    }

    private void doTakeBreak(Duration planned, Reason reason) {
        long now = clock.nanoTime();
        focusAccum += segmentElapsed(now);
        startSegment(now);
        breakPlanned = planned;
        breakTimeUpHandled = false;
        breakCount++;
        state = FocusState.BREAK;
        pending.add(new FocusEvent.StateChanged(FocusState.FOCUS, FocusState.BREAK, reason));
        checkpoint(true);
    }

    private void doResumeFocus(Reason reason) {
        long now = clock.nanoTime();
        long breakNanos = segmentElapsed(now);
        breakAccum += breakNanos;
        persistBreak(breakNanos);
        startSegment(now);
        breakPlanned = null;
        if (config.mode() == SessionMode.POMODORO && targetHandled) {
            blockStartFocus = focusAccum;
            targetHandled = false;
        }
        state = FocusState.FOCUS;
        pending.add(new FocusEvent.StateChanged(FocusState.BREAK, FocusState.FOCUS, reason));
        checkpoint(true);
    }

    private SessionSummary doEnd(SessionStatus forced, Reason reason) {
        long now = clock.nanoTime();
        long seg = segmentElapsed(now);
        if (state == FocusState.FOCUS) {
            focusAccum += seg;
        } else if (state == FocusState.BREAK) {
            breakAccum += seg;
            persistBreak(seg);
        }
        SessionStatus status = forced != null ? forced : naturalStatus();
        Instant end = clock.now();
        SessionRecord rec = new SessionRecord(sessionId, sessionStart, end,
                Duration.ofNanos(focusAccum).toMillis(), Duration.ofNanos(breakAccum).toMillis(), breakCount,
                config.mode(), status, config.profileId(), config.taskId(), config.projectId(), config.intention());
        try {
            store.finishSession(rec);
            store.clearCheckpoint();
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not save finished session", e);
            pending.add(new FocusEvent.PersistenceFailed("finish session", e));
        }
        FocusState from = state;
        state = FocusState.OFF;
        config = null;
        sessionId = -1;
        breakPlanned = null;
        SessionSummary summary = new SessionSummary(rec);
        pending.add(new FocusEvent.StateChanged(from, FocusState.OFF, reason));
        pending.add(new FocusEvent.SessionFinished(summary));
        return summary;
    }

    private SessionStatus naturalStatus() {
        return switch (config.mode()) {
            case OPEN_ENDED -> SessionStatus.COMPLETED;
            case COUNTDOWN -> focusAccum >= config.focusTarget().toNanos()
                    ? SessionStatus.COMPLETED : SessionStatus.ENDED_EARLY;
            case POMODORO -> completedBlocks > 0 ? SessionStatus.COMPLETED : SessionStatus.ENDED_EARLY;
        };
    }

    private void handleSuspension(Duration gap) {
        SleepBehavior behavior = sleepBehavior;
        pending.add(new FocusEvent.SuspensionDetected(gap, behavior));
        switch (behavior) {
            case PAUSE -> segExcluded += gap.toNanos();
            case END -> {
                segExcluded += gap.toNanos();
                doEnd(SessionStatus.INTERRUPTED, Reason.SLEEP);
            }
            case COUNT -> {
                // keep the time
            }
        }
    }

    private void checkFocusTarget() {
        Duration target = currentFocusTarget();
        if (target == null || targetHandled) {
            return;
        }
        long now = clock.nanoTime();
        long focus = focusAccum + segmentElapsed(now);
        long block = config.mode() == SessionMode.POMODORO ? focus - blockStartFocus : focus;
        if (block < target.toNanos()) {
            return;
        }
        targetHandled = true;
        if (config.mode() == SessionMode.COUNTDOWN) {
            doEnd(SessionStatus.COMPLETED, Reason.TIMER);
        } else if (config.mode() == SessionMode.POMODORO) {
            completedBlocks++;
            PomodoroSettings p = config.pomodoro();
            if (p.autoStartBreaks()) {
                Duration len = completedBlocks % p.blocksBeforeLongBreak() == 0 ? p.longBreak() : p.shortBreak();
                doTakeBreak(len, Reason.TIMER);
            } else {
                pending.add(new FocusEvent.FocusTargetReached(target));
            }
        }
    }

    private void checkBreakTarget() {
        if (breakPlanned == null || breakTimeUpHandled) {
            return;
        }
        long seg = segmentElapsed(clock.nanoTime());
        if (seg < breakPlanned.toNanos()) {
            return;
        }
        breakTimeUpHandled = true;
        boolean auto = config.autoResumeAfterBreak()
                || (config.mode() == SessionMode.POMODORO && config.pomodoro().autoStartBreaks());
        pending.add(new FocusEvent.BreakTimeUp(breakPlanned, auto));
        if (auto) {
            doResumeFocus(Reason.TIMER);
        }
    }

    private Duration currentFocusTarget() {
        if (config == null) {
            return null;
        }
        return switch (config.mode()) {
            case OPEN_ENDED -> null;
            case COUNTDOWN -> config.focusTarget();
            case POMODORO -> config.pomodoro().focus();
        };
    }

    private void startSegment(long now) {
        segStart = now;
        segExcluded = 0;
        segStartWall = clock.now();
    }

    private long segmentElapsed(long now) {
        return Math.max(0, now - segStart - segExcluded);
    }

    private void persistBreak(long breakNanos) {
        try {
            store.saveBreak(new BreakRecord(sessionId, segStartWall, clock.now(),
                    Duration.ofNanos(breakNanos).toMillis(), breakPlanned == null ? null : breakPlanned.toMillis()));
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not save break", e);
            pending.add(new FocusEvent.PersistenceFailed("save break", e));
        }
    }

    private void checkpoint(boolean force) {
        long now = clock.nanoTime();
        if (!force && now - lastCheckpointNano < CHECKPOINT_INTERVAL_NANOS) {
            return;
        }
        lastCheckpointNano = now;
        long seg = segmentElapsed(now);
        long focus = focusAccum + (state == FocusState.FOCUS ? seg : 0);
        long brk = breakAccum + (state == FocusState.BREAK ? seg : 0);
        try {
            store.saveCheckpoint(new ActiveCheckpoint(sessionId, state, config, sessionStart,
                    Duration.ofNanos(focus).toMillis(), Duration.ofNanos(brk).toMillis(), breakCount,
                    state == FocusState.BREAK ? Duration.ofNanos(seg).toMillis() : 0,
                    breakPlanned == null ? null : breakPlanned.toMillis(),
                    completedBlocks, Duration.ofNanos(blockStartFocus).toMillis(), clock.now()));
        } catch (RuntimeException e) {
            LOG.log(Level.FINE, "Checkpoint failed", e);
        }
    }

    private static void validateBreak(Duration planned) {
        if (planned != null && (planned.isNegative() || planned.isZero())) {
            throw new IllegalArgumentException("break must be positive or unlimited (null)");
        }
        if (planned != null && planned.compareTo(Duration.ofHours(12)) > 0) {
            throw new IllegalArgumentException("break too long");
        }
    }

    private List<FocusEvent> drain() {
        if (pending.isEmpty()) {
            return List.of();
        }
        List<FocusEvent> copy = List.copyOf(pending);
        pending.clear();
        return copy;
    }

    private void fire(List<FocusEvent> events) {
        for (FocusEvent e : events) {
            for (FocusListener l : listeners) {
                try {
                    l.onEvent(e);
                } catch (RuntimeException ex) {
                    LOG.log(Level.WARNING, "Focus listener failed", ex);
                }
            }
        }
    }
}
