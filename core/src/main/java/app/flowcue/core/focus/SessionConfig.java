package app.flowcue.core.focus;

import java.time.Duration;

/**
 * Immutable description of how a session should run.
 *
 * @param focusTarget          target for COUNTDOWN sessions; ignored otherwise
 * @param autoResumeAfterBreak resume focus automatically when a timed break ends
 */
public record SessionConfig(SessionMode mode,
                            Duration focusTarget,
                            PomodoroSettings pomodoro,
                            Duration defaultBreak,
                            boolean autoResumeAfterBreak,
                            Long profileId,
                            Long taskId,
                            Long projectId,
                            String intention) {

    public SessionConfig {
        if (mode == null) {
            mode = SessionMode.OPEN_ENDED;
        }
        if (mode == SessionMode.COUNTDOWN && (focusTarget == null || focusTarget.isZero() || focusTarget.isNegative())) {
            throw new IllegalArgumentException("Countdown sessions need a positive focus target");
        }
        if (mode == SessionMode.POMODORO && pomodoro == null) {
            pomodoro = PomodoroSettings.DEFAULT;
        }
        if (intention != null) {
            intention = intention.strip();
            if (intention.isEmpty()) {
                intention = null;
            } else if (intention.length() > 200) {
                intention = intention.substring(0, 200);
            }
        }
    }

    public static SessionConfig openEnded() {
        return new SessionConfig(SessionMode.OPEN_ENDED, null, null, Duration.ofMinutes(5), false,
                null, null, null, null);
    }

    public SessionConfig withTask(Long newTaskId, Long newProjectId) {
        return new SessionConfig(mode, focusTarget, pomodoro, defaultBreak, autoResumeAfterBreak,
                profileId, newTaskId, newProjectId, intention);
    }

    public SessionConfig withIntention(String text) {
        return new SessionConfig(mode, focusTarget, pomodoro, defaultBreak, autoResumeAfterBreak,
                profileId, taskId, projectId, text);
    }
}
