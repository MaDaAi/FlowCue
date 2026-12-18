package app.flowcue.app.service;

import app.flowcue.app.AppContext;
import app.flowcue.core.focus.FocusState;
import app.flowcue.core.model.FocusProfile;
import app.flowcue.core.model.FocusSchedule;
import app.flowcue.core.schedule.ScheduleCalculator;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Checks recurring focus schedules every 30 seconds while FlowCue runs (it does not wake the
 * computer or run when FlowCue is closed). Each occurrence fires at most once: a reminder, or an
 * automatic start only if the user explicitly enabled it and no session is running.
 */
public final class ScheduleService {
    private static final Logger LOG = Logger.getLogger(ScheduleService.class.getName());

    private final AppContext ctx;
    private final Set<String> fired = new HashSet<>();
    private final ScheduledFuture<?> task;

    public ScheduleService(AppContext ctx) {
        this.ctx = ctx;
        this.task = ctx.scheduler.scheduleWithFixedDelay(() -> ctx.io.execute(this::check), 10, 30, TimeUnit.SECONDS);
    }

    void check() {
        try {
            Instant now = Instant.now();
            List<FocusSchedule> all = ctx.store.schedules.all();
            for (FocusSchedule s : all) {
                ScheduleCalculator.activeAt(s, now, ctx.zone).ifPresent(o -> {
                    String key = s.id() + "@" + o.start().toInstant();
                    // only react within the first 10 minutes of the window, so opening the app late is quiet
                    if (fired.contains(key) || now.isAfter(o.start().toInstant().plusSeconds(600))) {
                        return;
                    }
                    fired.add(key);
                    FocusProfile p = s.profileId() == null ? null : ctx.store.profiles.find(s.profileId()).orElse(null);
                    if (s.autoStart() && ctx.engine.state() == FocusState.OFF) {
                        ctx.session.startFromSchedule(p);
                        ctx.notifier.notify("Scheduled focus started", s.name() + " - end it any time.");
                    } else if (s.remind() && ctx.engine.state() == FocusState.OFF) {
                        ctx.notifier.notify("Time to focus", s.name() + " is starting. Press Lock In when ready.");
                        ctx.notifier.banner(s.name() + " is scheduled now.", Notifier.Level.INFO, "Lock In",
                                () -> ctx.session.lockIn(p, null, null, null));
                    }
                });
            }
            if (fired.size() > 500) {
                fired.clear();
            }
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Schedule check failed", e);
        }
    }

    public void stop() {
        task.cancel(false);
    }
}
