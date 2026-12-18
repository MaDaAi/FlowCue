package app.flowcue.core.focus;

@FunctionalInterface
public interface FocusListener {
    void onEvent(FocusEvent event);
}
