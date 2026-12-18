package app.flowcue.core.model;

public enum RuleKind {
    /** Matches a process executable name, e.g. "discord.exe". */
    APP("Application"),
    /** Matches text in a browser window title, e.g. "YouTube Shorts". */
    WEBSITE("Website (browser title)");

    private final String label;

    RuleKind(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}
