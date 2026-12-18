package app.flowcue.core.focus;

public final class InvalidTransitionException extends IllegalStateException {
    private final FocusState from;
    private final String action;

    public InvalidTransitionException(FocusState from, String action) {
        super("Cannot " + action + " while " + from.label().toLowerCase());
        this.from = from;
        this.action = action;
    }

    public FocusState from() {
        return from;
    }

    public String action() {
        return action;
    }
}
