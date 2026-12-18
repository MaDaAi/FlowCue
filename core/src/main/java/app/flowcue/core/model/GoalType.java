package app.flowcue.core.model;

public enum GoalType {
    DAILY_FOCUS_MINUTES("Focus minutes per day"),
    DAILY_SESSIONS("Sessions per day"),
    WEEKLY_FOCUS_MINUTES("Focus minutes per week"),
    PROJECT_WEEKLY_MINUTES("Project minutes per week");

    private final String label;

    GoalType(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}
