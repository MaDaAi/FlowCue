package app.flowcue.app.service;

import app.flowcue.app.AppContext;
import app.flowcue.core.focus.ActiveCheckpoint;
import app.flowcue.core.focus.FocusEvent;
import app.flowcue.core.focus.FocusSnapshot;
import app.flowcue.core.focus.FocusState;
import app.flowcue.core.focus.InvalidTransitionException;
import app.flowcue.core.focus.PomodoroSettings;
import app.flowcue.core.focus.SessionConfig;
import app.flowcue.core.focus.SessionMode;
import app.flowcue.core.focus.SessionRecord;
import app.flowcue.core.focus.SessionSummary;
import app.flowcue.core.model.FocusProfile;
import app.flowcue.core.model.RestrictionLevel;
import app.flowcue.core.settings.AppSettings;
import app.flowcue.core.util.Durations;
import javafx.application.Platform;
import javafx.beans.property.LongProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.IntegerProperty;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Coordinates a focus session: engine transitions, music, restrictions, notifications and the
 * observable state the UI binds to. UI calls return immediately; work runs on the core thread.
 */
public final class SessionController {
    private static final Logger LOG = Logger.getLogger(SessionController.class.getName());

    private final AppContext ctx;
    private final ObjectProperty<FocusSnapshot> snapshot = new SimpleObjectProperty<>(FocusSnapshot.off());
    private final ObjectProperty<FocusState> state = new SimpleObjectProperty<>(FocusState.OFF);
    private final ObjectProperty<FocusProfile> activeProfile = new SimpleObjectProperty<>();
    private final ObjectProperty<SessionSummary> lastSummary = new SimpleObjectProperty<>();
    private final LongProperty todayFocusMillis = new SimpleLongProperty();
    private final IntegerProperty todaySessions = new SimpleIntegerProperty();

    private volatile FocusProfile sessionProfile;
    private volatile RestrictionLevel sessionRestriction = RestrictionLevel.MUSIC_ONLY;
    private volatile long focusAtSegmentStart;
    private volatile boolean longFocusReminded;

    public SessionController(AppContext ctx) {
        this.ctx = ctx;
        ctx.engine.addListener(this::onEngineEvent);
        ctx.scheduler.scheduleAtFixedRate(() -> ctx.core.execute(this::tick), 1, 1, TimeUnit.SECONDS);
        ctx.io.execute(() -> {
            FocusProfile p = initialProfile();
            fx(() -> activeProfile.set(p));
            refreshToday();
        });
    }

    private FocusProfile initialProfile() {
        AppSettings s = ctx.settings();
        Long id = s.lastProfileId != null ? s.lastProfileId : s.defaultProfileId;
        if (id != null) {
            Optional<FocusProfile> p = ctx.store.profiles.find(id);
            if (p.isPresent()) {
                return p.get();
            }
        }
        return ctx.store.profiles.findDefault().orElse(null);
    }

    // ------------------------------------------------------------------ observable state

    public ReadOnlyObjectProperty<FocusSnapshot> snapshotProperty() {
        return snapshot;
    }

    public ReadOnlyObjectProperty<FocusState> stateProperty() {
        return state;
    }

    public ObjectProperty<FocusProfile> activeProfileProperty() {
        return activeProfile;
    }

    public ObjectProperty<SessionSummary> lastSummaryProperty() {
        return lastSummary;
    }

    public LongProperty todayFocusMillisProperty() {
        return todayFocusMillis;
    }

    public IntegerProperty todaySessionsProperty() {
        return todaySessions;
    }

    public boolean isFocusing() {
        return ctx.engine.state() == FocusState.FOCUS;
    }

    public FocusProfile sessionProfile() {
        return sessionProfile;
    }

    public RestrictionLevel sessionRestriction() {
        return sessionRestriction;
    }

    // ------------------------------------------------------------------ commands

    /** Lock In with the active profile. */
    public void lockIn() {
        lockIn(activeProfile.get(), null, null, null);
    }

    public void lockIn(FocusProfile profile, String intention, Long taskId, Long projectId) {
        ctx.core.execute(() -> guard("start focus", () -> {
            if (ctx.engine.state() == FocusState.BREAK) {
                ctx.engine.resumeFocus();
                return;
            }
            if (ctx.engine.state() == FocusState.FOCUS) {
                return;
            }
            FocusProfile p = profile;
            SessionConfig cfg = buildConfig(p, intention, taskId, projectId);
            sessionProfile = p;
            sessionRestriction = effectiveRestriction(p);
            if (p != null) {
                ctx.updateSettings(s -> s.lastProfileId = p.id());
            }
            ctx.engine.lockIn(cfg);
        }));
    }

    /** Quick Lock In: last-used profile, no prompt. */
    public void quickLockIn() {
        ctx.io.execute(() -> {
            FocusProfile p = initialProfile();
            fx(() -> activeProfile.set(p));
            lockIn(p, null, null, null);
        });
    }

    public void takeBreak(Duration planned) {
        ctx.core.execute(() -> guard("take a break", () -> ctx.engine.takeBreak(planned)));
    }

    /** Break with the profile's default length. */
    public void takeDefaultBreak() {
        FocusSnapshot s = ctx.engine.snapshot();
        Duration d = s.config() != null && s.config().defaultBreak() != null ? s.config().defaultBreak()
                : Duration.ofMinutes(ctx.settings().breakMinutes);
        takeBreak(d);
    }

    public void resumeFocus() {
        ctx.core.execute(() -> guard("resume focus", ctx.engine::resumeFocus));
    }

    public void extendBreak(Duration extra) {
        ctx.core.execute(() -> guard("extend the break", () -> ctx.engine.extendBreak(extra)));
    }

    public void changeBreak(Duration planned) {
        ctx.core.execute(() -> guard("change the break", () -> ctx.engine.changeBreakDuration(planned)));
    }

    public void endSession() {
        ctx.core.execute(() -> guard("end the session", ctx.engine::endSession));
    }

    /** Keyboard/tray toggle: Off -> Lock In, Focus -> End, Break -> Resume. */
    public void toggleFocus() {
        switch (ctx.engine.state()) {
            case OFF -> lockIn();
            case FOCUS -> endSession();
            case BREAK -> resumeFocus();
        }
    }

    public void attachTask(Long taskId, Long projectId) {
        ctx.core.execute(() -> ctx.engine.attachTask(taskId, projectId));
    }

    /** Starts a session triggered by a schedule (only if nothing is running). */
    public void startFromSchedule(FocusProfile p) {
        ctx.core.execute(() -> {
            if (ctx.engine.state() == FocusState.OFF) {
                sessionProfile = p;
                sessionRestriction = effectiveRestriction(p);
                ctx.engine.lockIn(buildConfig(p, null, null, null));
            }
        });
    }

    private void guard(String what, Runnable r) {
        try {
            r.run();
        } catch (InvalidTransitionException e) {
            LOG.info("Ignored request to " + what + ": " + e.getMessage());
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not " + what, e);
            ctx.notifier.banner("Couldn't " + what + ". Please try again.", Notifier.Level.ERROR);
        }
    }

    SessionConfig buildConfig(FocusProfile p, String intention, Long taskId, Long projectId) {
        AppSettings s = ctx.settings();
        SessionMode mode = p != null ? p.mode() : s.defaultMode;
        int focus = p != null ? p.focusMinutes() : s.focusMinutes;
        int brk = p != null ? p.breakMinutes() : s.breakMinutes;
        PomodoroSettings pomo = mode == SessionMode.POMODORO
                ? new PomodoroSettings(Duration.ofMinutes(p != null ? focus : s.pomodoroFocus),
                Duration.ofMinutes(p != null ? brk : s.pomodoroShortBreak), Duration.ofMinutes(s.pomodoroLongBreak),
                s.pomodoroBlocks, s.pomodoroAutoBreaks)
                : null;
        Long project = projectId != null ? projectId : p != null ? p.projectId() : null;
        return new SessionConfig(mode, mode == SessionMode.COUNTDOWN ? Duration.ofMinutes(focus) : null, pomo,
                Duration.ofMinutes(brk), (p != null && p.autoResume()) || s.autoResume,
                p == null ? null : p.id(), taskId, project, intention);
    }

    RestrictionLevel effectiveRestriction(FocusProfile p) {
        AppSettings s = ctx.settings();
        RestrictionLevel a = s.restrictionLevel;
        RestrictionLevel b = p == null ? RestrictionLevel.MUSIC_ONLY : p.restriction();
        RestrictionLevel max = a.ordinal() >= b.ordinal() ? a : b;
        if (max == RestrictionLevel.STRICT && !s.strictModeAcknowledged) {
            return RestrictionLevel.GENTLE;
        }
        return max;
    }

    // ------------------------------------------------------------------ engine events (core thread)

    private void onEngineEvent(FocusEvent e) {
        switch (e) {
            case FocusEvent.StateChanged sc -> onStateChanged(sc);
            case FocusEvent.BreakTimeUp up -> ctx.notifier.notify("Break's over",
                    up.autoResumed() ? "Focus resumed. Welcome back." : "Resume focus when you're ready.");
            case FocusEvent.FocusTargetReached t -> ctx.notifier.notify("Focus block complete",
                    Durations.human(t.target()) + " done. Take a break whenever you like.");
            case FocusEvent.SuspensionDetected s -> {
                LOG.info("Suspension of " + s.gap().toSeconds() + "s detected; applied " + s.appliedBehavior());
                if (s.gap().toMinutes() >= 1) {
                    ctx.notifier.banner("Your computer was asleep for " + Durations.human(s.gap())
                            + switch (s.appliedBehavior()) {
                        case PAUSE -> ". That time wasn't counted as focus.";
                        case END -> ", so the session was ended and saved.";
                        case COUNT -> ". That time was counted.";
                    }, Notifier.Level.INFO);
                }
            }
            case FocusEvent.WallClockJump j -> LOG.info("Wall clock changed by " + j.jump().toSeconds() + "s");
            case FocusEvent.SessionFinished f -> {
                fx(() -> lastSummary.set(f.summary()));
                refreshToday();
            }
            case FocusEvent.PersistenceFailed pf -> ctx.notifier.banner(
                    "Couldn't save to the local database (" + pf.operation() + "). Focus continues.", Notifier.Level.ERROR);
        }
    }

    private void onStateChanged(FocusEvent.StateChanged sc) {
        FocusSnapshot snap = ctx.engine.snapshot();
        fx(() -> {
            state.set(sc.to());
            snapshot.set(snap);
        });
        FocusProfile p = sessionProfile;
        AppSettings s = ctx.settings();
        boolean recovery = sc.reason() == FocusEvent.Reason.RECOVERY;
        switch (sc.to()) {
            case FOCUS -> {
                focusAtSegmentStart = snap.focusElapsed().toMillis();
                longFocusReminded = false;
                ctx.distractions.start(sessionRestriction, p == null ? null : p.id());
                if (sc.from() == FocusState.OFF && !recovery) {
                    ctx.music.onFocusStart(p);
                    ctx.notifier.chime();
                    if (sc.reason() == FocusEvent.Reason.SCHEDULE || sc.reason() == FocusEvent.Reason.USER) {
                        ctx.notifier.notify("Locked in", p == null ? "Focus started." : p.name() + " focus started.");
                    }
                } else if (sc.from() == FocusState.BREAK) {
                    ctx.music.onFocusResume(p);
                }
            }
            case BREAK -> {
                ctx.distractions.pauseForBreak();
                if (!recovery) {
                    ctx.music.onBreakStart(p != null ? p.breakMusic() : s.breakMusic, p);
                }
            }
            case OFF -> {
                ctx.distractions.stop();
                ctx.music.onSessionEnd(s.endMusic);
                sessionProfile = null;
            }
        }
    }

    // ------------------------------------------------------------------ ticking

    private void tick() {
        try {
            ctx.engine.tick();
            FocusSnapshot snap = ctx.engine.snapshot();
            fx(() -> snapshot.set(snap));
            int remindAfter = ctx.settings().longFocusReminderMinutes;
            if (remindAfter > 0 && snap.state() == FocusState.FOCUS && !longFocusReminded
                    && snap.focusElapsed().toMillis() - focusAtSegmentStart >= remindAfter * 60_000L) {
                longFocusReminded = true;
                ctx.notifier.notify("Time for a stretch?", "You've focused for " + remindAfter
                        + " minutes straight. A short break is always available.");
            }
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Tick failed", e);
        }
    }

    public void refreshToday() {
        ctx.io.execute(() -> {
            try {
                LocalDate today = LocalDate.now(ctx.zone);
                var i = ctx.insights.between(today, today.plusDays(1));
                fx(() -> {
                    todayFocusMillis.set(i.totalFocusMillis());
                    todaySessions.set(i.sessions());
                });
            } catch (RuntimeException e) {
                LOG.log(Level.WARNING, "Could not load today's totals", e);
            }
        });
    }

    // ------------------------------------------------------------------ recovery

    public Optional<ActiveCheckpoint> pendingRecovery() {
        return ctx.engine.pendingRecovery();
    }

    public void recover(ActiveCheckpoint cp) {
        ctx.core.execute(() -> guard("recover the session", () -> {
            FocusProfile p = cp.config() != null && cp.config().profileId() != null
                    ? ctx.store.profiles.find(cp.config().profileId()).orElse(null) : null;
            sessionProfile = p;
            sessionRestriction = effectiveRestriction(p);
            ctx.engine.recover(cp);
        }));
    }

    public void discardRecovery(ActiveCheckpoint cp) {
        ctx.core.execute(() -> {
            SessionRecord r = ctx.engine.discardRecovery(cp);
            LOG.info("Saved interrupted session " + r.id());
            refreshToday();
        });
    }

    /** Called on quit: a running session is checkpointed so it can be recovered next launch. */
    public void shutdown() {
        try {
            ctx.core.submit(() -> {
                ctx.distractions.stop();
                ctx.engine.flush();
            }).get(2, TimeUnit.SECONDS);
        } catch (Exception e) {
            LOG.log(Level.FINE, "Shutdown tick failed", e);
        }
    }

    public List<FocusProfile> profiles() {
        return ctx.store.profiles.all();
    }

    private static void fx(Runnable r) {
        try {
            Platform.runLater(r);
        } catch (IllegalStateException ignored) {
            // toolkit not running
        }
    }
}
