package app.flowcue.core.model;

public enum TaskPriority {
    LOW("Low"), NORMAL("Normal"), HIGH("High");

    private final String label;

    TaskPriority(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}
