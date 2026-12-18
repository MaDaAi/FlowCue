package app.flowcue.core.distraction;

import app.flowcue.core.model.DistractionRule;
import app.flowcue.core.model.RuleKind;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Pure matching logic: decides whether the foreground app (and, if the user enabled it, the
 * browser window title) matches a block rule. Allow rules win over block rules. Window titles
 * are only compared in memory and are never stored.
 */
public final class DistractionMatcher {
    public static final Set<String> BROWSERS = Set.of("chrome.exe", "msedge.exe", "firefox.exe", "brave.exe",
            "opera.exe", "vivaldi.exe", "arc.exe", "chromium.exe", "google chrome", "safari", "firefox", "chrome",
            "chromium", "brave-browser", "microsoft-edge");

    private DistractionMatcher() {
    }

    public record Foreground(String processName, String windowTitle) {
    }

    public static Optional<DistractionRule> match(Foreground fg, List<DistractionRule> rules, Long profileId,
                                                  boolean matchTitles) {
        if (fg == null || fg.processName() == null) {
            return Optional.empty();
        }
        String proc = fg.processName().toLowerCase(Locale.ROOT);
        String title = fg.windowTitle() == null ? "" : fg.windowTitle().toLowerCase(Locale.ROOT);
        boolean browser = BROWSERS.contains(proc);
        DistractionRule hit = null;
        for (DistractionRule r : rules) {
            if (!r.enabled() || (r.profileId() != null && !r.profileId().equals(profileId))) {
                continue;
            }
            boolean matches = switch (r.kind()) {
                case APP -> appMatches(proc, r.pattern());
                case WEBSITE -> matchTitles && browser && title.contains(r.pattern());
            };
            if (!matches) {
                continue;
            }
            if (r.allow()) {
                return Optional.empty();
            }
            if (hit == null) {
                hit = r;
            }
        }
        return Optional.ofNullable(hit);
    }

    static boolean appMatches(String proc, String pattern) {
        String p = pattern.toLowerCase(Locale.ROOT);
        if (proc.equals(p)) {
            return true;
        }
        String bare = proc.endsWith(".exe") ? proc.substring(0, proc.length() - 4) : proc;
        String barePattern = p.endsWith(".exe") ? p.substring(0, p.length() - 4) : p;
        return bare.equals(barePattern);
    }

    /** Never restrict these, whatever the user lists: shell, recovery and accessibility tools and FlowCue itself. */
    public static final Set<String> PROTECTED = Set.of("explorer.exe", "taskmgr.exe", "flowcue.exe", "java.exe",
            "javaw.exe", "winlogon.exe", "lockapp.exe", "systemsettings.exe", "narrator.exe", "magnify.exe",
            "osk.exe", "cmd.exe", "powershell.exe", "pwsh.exe", "windowsterminal.exe", "searchhost.exe",
            "startmenuexperiencehost.exe", "shellexperiencehost.exe", "applicationframehost.exe");

    public static boolean isProtected(String processName) {
        return processName != null && PROTECTED.contains(processName.toLowerCase(Locale.ROOT));
    }

    public static boolean isApp(DistractionRule r) {
        return r.kind() == RuleKind.APP;
    }
}
