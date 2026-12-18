package app.flowcue.app;

/**
 * Plain entry point. JavaFX requires the class passed to the launcher not to extend
 * Application when JavaFX is on the class path, so this class delegates.
 */
public final class Launcher {
    private Launcher() {
    }

    public static void main(String[] args) {
        FlowCueApp.main(args);
    }
}
