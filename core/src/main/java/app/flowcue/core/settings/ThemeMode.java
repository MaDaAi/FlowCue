package app.flowcue.core.settings;

public enum ThemeMode {
    DARK("Dark"), LIGHT("Light"), SYSTEM("Match system");

    private final String label;

    ThemeMode(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}
