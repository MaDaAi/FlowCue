package app.flowcue.app;

import java.nio.file.Files;
import java.nio.file.Path;

/** Per-user data locations. Override with -Dflowcue.home=... (used by tests and portable runs). */
public final class AppPaths {
    private AppPaths() {
    }

    public static Path dataDir() {
        String override = System.getProperty("flowcue.home");
        if (override != null && !override.isBlank()) {
            return Path.of(override);
        }
        String os = System.getProperty("os.name", "").toLowerCase();
        String home = System.getProperty("user.home");
        if (os.startsWith("windows")) {
            String local = System.getenv("LOCALAPPDATA");
            return Path.of(local != null ? local : home, "FlowCue");
        }
        if (os.contains("mac")) {
            return Path.of(home, "Library", "Application Support", "FlowCue");
        }
        String xdg = System.getenv("XDG_DATA_HOME");
        return Path.of(xdg != null && !xdg.isBlank() ? xdg : Path.of(home, ".local", "share").toString(), "flowcue");
    }

    public static Path database() {
        return dataDir().resolve("flowcue.db");
    }

    public static Path logs() {
        return dataDir().resolve("logs");
    }

    /**
     * Location of the optional Python tools: next to the installed app ("python" folder inside the
     * app directory), or the repository's python folder during development.
     */
    public static Path pythonTools() {
        String override = System.getProperty("flowcue.python");
        if (override != null) {
            return Path.of(override);
        }
        String appPath = System.getProperty("jpackage.app-path");
        if (appPath != null) {
            Path p = Path.of(appPath).getParent().resolve("app").resolve("python");
            if (Files.isDirectory(p)) {
                return p;
            }
        }
        Path cwd = Path.of("").toAbsolutePath();
        for (Path p = cwd; p != null; p = p.getParent()) {
            Path candidate = p.resolve("python");
            if (Files.isRegularFile(candidate.resolve("run_flowcue_tools.py"))) {
                return candidate;
            }
        }
        return null;
    }
}
