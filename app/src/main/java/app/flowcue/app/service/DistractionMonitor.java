package app.flowcue.app.service;

import app.flowcue.app.AppContext;
import app.flowcue.core.distraction.DistractionMatcher;
import app.flowcue.core.model.DistractionRule;
import app.flowcue.core.model.RestrictionLevel;
import app.flowcue.platform.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Optional distraction management during FOCUS only.
 *
 * <ul>
 *   <li>Gentle: a dismissible reminder when a listed app (or, if enabled, browser title) is in front.</li>
 *   <li>Strict: additionally minimizes that window. Apps are never closed or killed.</li>
 * </ul>
 * Restrictions are purely in-process: nothing is written to the system (no hosts file, services
 * or policies), so a crash, restart or uninstall can never leave the user locked out. Breaks and
 * ending the session stop them immediately, and "Pause restrictions" is an always-available exit.
 */
public final class DistractionMonitor {
    private static final Logger LOG = Logger.getLogger(DistractionMonitor.class.getName());
    private static final Duration REMINDER_COOLDOWN = Duration.ofMinutes(3);

    private final AppContext ctx;
    private final BooleanProperty active = new SimpleBooleanProperty(false);
    private final Map<Long, Instant> lastReminder = new HashMap<>();
    private ScheduledFuture<?> task;
    private volatile RestrictionLevel level = RestrictionLevel.MUSIC_ONLY;
    private volatile Long profileId;
    private volatile List<DistractionRule> rules = List.of();
    private volatile Instant pausedUntil = Instant.MIN;

    public DistractionMonitor(AppContext ctx) {
        this.ctx = ctx;
    }

    public BooleanProperty activeProperty() {
        return active;
    }

    public synchronized void start(RestrictionLevel lvl, Long profile) {
        stopTask();
        level = lvl;
        profileId = profile;
        if (lvl == RestrictionLevel.MUSIC_ONLY || !ctx.platform.supports(Platform.Feature.FOREGROUND_APP)) {
            setActive(false);
            return;
        }
        try {
            rules = ctx.store.rules.all();
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not load distraction rules", e);
            rules = List.of();
        }
        if (rules.stream().noneMatch(r -> r.enabled() && !r.allow())) {
            setActive(false);
            return;
        }
        task = ctx.scheduler.scheduleWithFixedDelay(this::check, 2, 2, TimeUnit.SECONDS);
        setActive(true);
    }

    /** Breaks lift all restrictions. */
    public synchronized void pauseForBreak() {
        stopTask();
        setActive(false);
    }

    public synchronized void stop() {
        stopTask();
        lastReminder.clear();
        pausedUntil = Instant.MIN;
        setActive(false);
    }

    /** Emergency exit: lifts restrictions for the given time without ending focus. */
    public void pauseFor(Duration d) {
        pausedUntil = Instant.now().plus(d);
        ctx.notifier.banner("Restrictions paused for " + d.toMinutes() + " minutes.", Notifier.Level.INFO);
    }

    public boolean isPaused() {
        return Instant.now().isBefore(pausedUntil);
    }

    private void stopTask() {
        if (task != null) {
            task.cancel(false);
            task = null;
        }
    }

    private void setActive(boolean on) {
        try {
            javafx.application.Platform.runLater(() -> active.set(on));
        } catch (IllegalStateException ignored) {
            // toolkit not running
        }
    }

    private void check() {
        try {
            if (isPaused() || !ctx.session.isFocusing()) {
                return;
            }
            Optional<DistractionMatcher.Foreground> fg = ctx.platform.foreground();
            if (fg.isEmpty() || DistractionMatcher.isProtected(fg.get().processName())) {
                return;
            }
            Optional<DistractionRule> hit = DistractionMatcher.match(fg.get(), rules, profileId,
                    ctx.settings().matchBrowserTitles);
            if (hit.isEmpty()) {
                return;
            }
            DistractionRule r = hit.get();
            boolean minimized = false;
            if (level == RestrictionLevel.STRICT) {
                minimized = ctx.platform.minimizeForeground(fg.get().processName());
            }
            Instant last = lastReminder.get(r.id());
            if (last == null || Instant.now().isAfter(last.plus(REMINDER_COOLDOWN))) {
                lastReminder.put(r.id(), Instant.now());
                ctx.notifier.notify("You're locked in",
                        r.displayName() + (minimized ? " was minimized." : " is on your distraction list.")
                                + " Take a break any time if you need it.");
            }
        } catch (RuntimeException e) {
            LOG.log(Level.FINE, "Distraction check failed", e);
        }
    }
}
