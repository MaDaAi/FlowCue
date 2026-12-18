package app.flowcue.core.focus;

import app.flowcue.core.time.ManualClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FocusEngineTest {
    ManualClock clock;
    RecordingStore store;
    FocusEngine engine;
    List<FocusEvent> events;

    @BeforeEach
    void setUp() {
        clock = new ManualClock(Instant.parse("2026-03-02T09:00:00Z"));
        store = new RecordingStore();
        engine = new FocusEngine(clock, store);
        events = new ArrayList<>();
        engine.addListener(events::add);
    }

    private void run(Duration d) {
        // simulate a 1 s scheduler
        long secs = d.getSeconds();
        for (long i = 0; i < secs; i++) {
            clock.advance(Duration.ofSeconds(1));
            engine.tick();
        }
    }

    @Test
    void startsOff() {
        assertEquals(FocusState.OFF, engine.state());
        assertEquals(FocusState.OFF, engine.snapshot().state());
    }

    @Test
    void lockInStartsFocusAndRecordsSession() {
        assertTrue(engine.lockIn(SessionConfig.openEnded()));
        assertEquals(FocusState.FOCUS, engine.state());
        assertEquals(1, store.created);
        assertNotNull(store.checkpoint);
        assertInstanceOf(FocusEvent.StateChanged.class, events.get(0));
    }

    @Test
    void duplicateLockInIsNoOp() {
        engine.lockIn(null);
        assertFalse(engine.lockIn(null));
        assertEquals(1, store.created, "no duplicate session records");
    }

    @Test
    void lockInDuringBreakResumesFocus() {
        engine.lockIn(null);
        engine.takeBreak(Duration.ofMinutes(5));
        assertTrue(engine.lockIn(null));
        assertEquals(FocusState.FOCUS, engine.state());
        assertEquals(1, store.created);
    }

    @Test
    void focusAndBreakTimeAreSeparate() {
        engine.lockIn(null);
        run(Duration.ofMinutes(10));
        engine.takeBreak(Duration.ofMinutes(5));
        run(Duration.ofMinutes(3));
        FocusSnapshot s = engine.snapshot();
        assertEquals(Duration.ofMinutes(10), s.focusElapsed());
        assertEquals(Duration.ofMinutes(3), s.breakElapsed());
        assertEquals(Duration.ofMinutes(2), s.breakRemaining());
        engine.resumeFocus();
        run(Duration.ofMinutes(5));
        SessionSummary sum = engine.endSession();
        assertEquals(15 * 60_000, sum.record().focusMillis());
        assertEquals(3 * 60_000, sum.record().breakMillis());
        assertEquals(1, sum.record().breakCount());
        assertEquals(SessionStatus.COMPLETED, sum.record().status());
        assertEquals(1, store.breaks.size());
        assertEquals(3 * 60_000, store.breaks.get(0).actualMillis());
        assertEquals(5 * 60_000L, store.breaks.get(0).plannedMillis());
        assertNull(store.checkpoint, "checkpoint cleared on end");
        assertEquals(FocusState.OFF, engine.state());
    }

    @Test
    void invalidTransitionsThrow() {
        assertThrows(InvalidTransitionException.class, () -> engine.takeBreak(null));
        assertThrows(InvalidTransitionException.class, engine::resumeFocus);
        assertThrows(InvalidTransitionException.class, engine::endSession);
        engine.lockIn(null);
        assertThrows(InvalidTransitionException.class, engine::resumeFocus);
        assertThrows(InvalidTransitionException.class, () -> engine.extendBreak(Duration.ofMinutes(1)));
        engine.takeBreak(null);
        assertThrows(InvalidTransitionException.class, () -> engine.takeBreak(null));
    }

    @Test
    void rejectsBadBreakDurations() {
        engine.lockIn(null);
        assertThrows(IllegalArgumentException.class, () -> engine.takeBreak(Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> engine.takeBreak(Duration.ofMinutes(-3)));
        assertThrows(IllegalArgumentException.class, () -> engine.takeBreak(Duration.ofHours(13)));
        assertEquals(FocusState.FOCUS, engine.state());
    }

    @Test
    void timedBreakNotifiesOnceAndStaysOnBreakWithoutAutoResume() {
        engine.lockIn(SessionConfig.openEnded());
        engine.takeBreak(Duration.ofMinutes(5));
        run(Duration.ofMinutes(7));
        long ups = events.stream().filter(e -> e instanceof FocusEvent.BreakTimeUp).count();
        assertEquals(1, ups);
        assertEquals(FocusState.BREAK, engine.state());
    }

    @Test
    void timedBreakAutoResumes() {
        SessionConfig cfg = new SessionConfig(SessionMode.OPEN_ENDED, null, null, Duration.ofMinutes(5), true,
                null, null, null, null);
        engine.lockIn(cfg);
        engine.takeBreak(Duration.ofMinutes(5));
        run(Duration.ofMinutes(6));
        assertEquals(FocusState.FOCUS, engine.state());
        assertEquals(Duration.ofMinutes(5), engine.snapshot().breakElapsed());
    }

    @Test
    void extendAndChangeBreak() {
        engine.lockIn(null);
        engine.takeBreak(Duration.ofMinutes(5));
        run(Duration.ofMinutes(4));
        engine.extendBreak(Duration.ofMinutes(5));
        assertEquals(Duration.ofMinutes(6), engine.snapshot().breakRemaining());
        engine.changeBreakDuration(null);
        assertNull(engine.snapshot().breakRemaining());
        run(Duration.ofMinutes(30));
        assertTrue(events.stream().noneMatch(e -> e instanceof FocusEvent.BreakTimeUp));
    }

    @Test
    void unlimitedBreakNeverEnds() {
        engine.lockIn(null);
        engine.takeBreak(null);
        run(Duration.ofMinutes(90));
        assertEquals(FocusState.BREAK, engine.state());
    }

    @Test
    void countdownCompletesAutomatically() {
        engine.lockIn(new SessionConfig(SessionMode.COUNTDOWN, Duration.ofMinutes(20), null, null, false,
                null, null, null, null));
        run(Duration.ofMinutes(21));
        assertEquals(FocusState.OFF, engine.state());
        assertEquals(1, store.finished.size());
        assertEquals(SessionStatus.COMPLETED, store.finished.get(0).status());
        assertEquals(20 * 60_000, store.finished.get(0).focusMillis(), 1000);
    }

    @Test
    void countdownEndedEarly() {
        engine.lockIn(new SessionConfig(SessionMode.COUNTDOWN, Duration.ofMinutes(20), null, null, false,
                null, null, null, null));
        run(Duration.ofMinutes(5));
        assertEquals(SessionStatus.ENDED_EARLY, engine.endSession().record().status());
    }

    @Test
    void pomodoroCyclesShortAndLongBreaks() {
        PomodoroSettings p = new PomodoroSettings(Duration.ofMinutes(25), Duration.ofMinutes(5),
                Duration.ofMinutes(15), 2, true);
        engine.lockIn(new SessionConfig(SessionMode.POMODORO, null, p, null, false, null, null, null, null));
        run(Duration.ofMinutes(25));
        assertEquals(FocusState.BREAK, engine.state());
        assertEquals(Duration.ofMinutes(5), engine.snapshot().breakPlanned());
        run(Duration.ofMinutes(5));
        assertEquals(FocusState.FOCUS, engine.state());
        assertEquals(Duration.ZERO, engine.snapshot().blockElapsed());
        run(Duration.ofMinutes(25));
        assertEquals(FocusState.BREAK, engine.state());
        assertEquals(Duration.ofMinutes(15), engine.snapshot().breakPlanned(), "long break after 2 blocks");
        assertEquals(2, engine.snapshot().completedBlocks());
        SessionSummary s = engine.endSession();
        assertEquals(SessionStatus.COMPLETED, s.record().status());
        assertEquals(50 * 60_000, s.record().focusMillis());
    }

    @Test
    void pomodoroWithoutAutoBreakNotifiesTargetOnce() {
        PomodoroSettings p = new PomodoroSettings(Duration.ofMinutes(25), Duration.ofMinutes(5),
                Duration.ofMinutes(15), 4, false);
        engine.lockIn(new SessionConfig(SessionMode.POMODORO, null, p, null, false, null, null, null, null));
        run(Duration.ofMinutes(30));
        assertEquals(FocusState.FOCUS, engine.state());
        assertEquals(1, events.stream().filter(e -> e instanceof FocusEvent.FocusTargetReached).count());
    }

    @Test
    void sleepIsExcludedByDefault() {
        engine.lockIn(null);
        run(Duration.ofMinutes(10));
        clock.advance(Duration.ofHours(8)); // laptop closed overnight
        engine.tick();
        run(Duration.ofMinutes(5));
        assertEquals(Duration.ofMinutes(15), engine.snapshot().focusElapsed());
        assertTrue(events.stream().anyMatch(e -> e instanceof FocusEvent.SuspensionDetected));
    }

    @Test
    void sleepCanEndSession() {
        engine.setSleepBehavior(SleepBehavior.END);
        engine.lockIn(null);
        run(Duration.ofMinutes(10));
        clock.advance(Duration.ofHours(2));
        engine.tick();
        assertEquals(FocusState.OFF, engine.state());
        SessionRecord r = store.finished.get(0);
        assertEquals(SessionStatus.INTERRUPTED, r.status());
        assertEquals(10 * 60_000, r.focusMillis());
    }

    @Test
    void sleepCanBeCounted() {
        engine.setSleepBehavior(SleepBehavior.COUNT);
        engine.lockIn(null);
        clock.advance(Duration.ofHours(1));
        engine.tick();
        assertEquals(Duration.ofHours(1), engine.snapshot().focusElapsed());
    }

    @Test
    void sleepDuringBreakIsExcludedFromBreak() {
        engine.lockIn(null);
        engine.takeBreak(null);
        run(Duration.ofMinutes(2));
        clock.advance(Duration.ofHours(1));
        engine.tick();
        assertEquals(Duration.ofMinutes(2), engine.snapshot().breakElapsed());
    }

    @Test
    void wallClockChangeDoesNotAffectElapsed() {
        engine.lockIn(null);
        run(Duration.ofMinutes(5));
        clock.shiftWall(Duration.ofHours(-3));
        engine.tick();
        run(Duration.ofMinutes(5));
        assertEquals(Duration.ofMinutes(10), engine.snapshot().focusElapsed());
        assertTrue(events.stream().anyMatch(e -> e instanceof FocusEvent.WallClockJump));
        assertTrue(events.stream().noneMatch(e -> e instanceof FocusEvent.SuspensionDetected));
    }

    @Test
    void missedTicksDoNotLoseTime() {
        engine.lockIn(null);
        clock.advance(Duration.ofSeconds(20)); // under the suspension threshold, no ticks
        assertEquals(Duration.ofSeconds(20), engine.snapshot().focusElapsed());
    }

    @Test
    void recoverRestoresFocusState() {
        engine.lockIn(null);
        run(Duration.ofMinutes(12));
        ActiveCheckpoint cp = store.checkpoint;
        assertNotNull(cp);

        // "restart": new engine over same store
        FocusEngine fresh = new FocusEngine(clock, store);
        assertTrue(fresh.pendingRecovery().isPresent());
        fresh.recover(fresh.pendingRecovery().orElseThrow());
        assertEquals(FocusState.FOCUS, fresh.state());
        assertEquals(cp.focusMillis(), fresh.snapshot().focusElapsed().toMillis());
        assertEquals(1, store.created, "recovery reuses the original session");
        run(Duration.ZERO);
        fresh.endSession();
        assertEquals(1, store.finished.size());
    }

    @Test
    void recoverRestoresBreakWithRemainingTime() {
        engine.lockIn(null);
        run(Duration.ofMinutes(10));
        engine.takeBreak(Duration.ofMinutes(10));
        run(Duration.ofMinutes(4));
        engine.extendBreak(Duration.ofMinutes(1)); // forces a checkpoint at 4 min
        FocusEngine fresh = new FocusEngine(clock, store);
        fresh.recover(store.checkpoint);
        FocusSnapshot s = fresh.snapshot();
        assertEquals(FocusState.BREAK, s.state());
        assertEquals(Duration.ofMinutes(7), s.breakRemaining());
        assertEquals(Duration.ofMinutes(4), s.breakElapsed());
        assertEquals(1, s.breakCount());
    }

    @Test
    void discardRecoveryFinalizesAsInterrupted() {
        engine.lockIn(null);
        run(Duration.ofMinutes(3));
        FocusEngine fresh = new FocusEngine(clock, store);
        SessionRecord r = fresh.discardRecovery(store.checkpoint);
        assertEquals(SessionStatus.INTERRUPTED, r.status());
        assertNull(store.checkpoint);
        assertEquals(1, store.finished.size());
    }

    @Test
    void persistenceFailureNeverBlocksFocus() {
        store.failAll = true;
        engine.lockIn(null);
        assertEquals(FocusState.FOCUS, engine.state());
        run(Duration.ofMinutes(1));
        engine.takeBreak(null);
        engine.resumeFocus();
        engine.endSession();
        assertEquals(FocusState.OFF, engine.state());
        assertTrue(events.stream().anyMatch(e -> e instanceof FocusEvent.PersistenceFailed));
    }

    @Test
    void listenerExceptionsAreContained() {
        engine.addListener(e -> {
            throw new RuntimeException("boom");
        });
        engine.lockIn(null);
        assertEquals(FocusState.FOCUS, engine.state());
    }

    @Test
    void attachTaskUpdatesSession() {
        engine.lockIn(null);
        engine.attachTask(7L, 3L);
        run(Duration.ofMinutes(1));
        SessionRecord r = engine.endSession().record();
        assertEquals(7L, r.taskId());
        assertEquals(3L, r.projectId());
    }

    @Test
    void concurrentCommandsProduceOneSession() throws Exception {
        Thread[] ts = new Thread[8];
        for (int i = 0; i < ts.length; i++) {
            ts[i] = new Thread(() -> engine.lockIn(null));
            ts[i].start();
        }
        for (Thread t : ts) {
            t.join();
        }
        assertEquals(1, store.created);
    }

    @Test
    void intentionIsTrimmedAndBounded() {
        SessionConfig c = SessionConfig.openEnded().withIntention("   " + "x".repeat(500) + "  ");
        assertEquals(200, c.intention().length());
        assertNull(SessionConfig.openEnded().withIntention("   ").intention());
    }
}
