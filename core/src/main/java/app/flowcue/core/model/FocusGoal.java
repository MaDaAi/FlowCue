package app.flowcue.core.model;

public record FocusGoal(long id, GoalType type, int target, Long projectId, boolean enabled) {
    public FocusGoal {
        if (type == null) {
            throw new IllegalArgumentException("Goal type required");
        }
        if (target < 1 || target > 100_000) {
            throw new IllegalArgumentException("Goal target out of range");
        }
        if (type == GoalType.PROJECT_WEEKLY_MINUTES && projectId == null) {
            throw new IllegalArgumentException("Project goals need a project");
        }
    }
}
