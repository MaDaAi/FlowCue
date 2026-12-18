package app.flowcue.app.ui;

import app.flowcue.core.settings.AppSettings;
import app.flowcue.core.settings.ThemeMode;
import com.sun.jna.platform.win32.Advapi32Util;
import com.sun.jna.platform.win32.WinReg;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.DialogPane;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Applies the FlowCue design tokens, theme, accent colour and font scale to scenes. */
public final class Theme {
    private static final String BASE = css("base.css");
    private static final String DARK = css("dark.css");
    private static final String LIGHT = css("light.css");
    private static final List<Scene> SCENES = new ArrayList<>();
    private static AppSettings current;

    private Theme() {
    }

    private static String css(String name) {
        return Objects.requireNonNull(Theme.class.getResource("/app/flowcue/app/css/" + name), name).toExternalForm();
    }

    public static void register(Scene scene, AppSettings s) {
        if (!SCENES.contains(scene)) {
            SCENES.add(scene);
        }
        apply(scene, s);
    }

    public static void unregister(Scene scene) {
        SCENES.remove(scene);
    }

    public static void applyAll(AppSettings s) {
        current = s;
        for (Scene sc : List.copyOf(SCENES)) {
            apply(sc, s);
        }
    }

    public static boolean isDark(AppSettings s) {
        return switch (s.theme) {
            case DARK -> true;
            case LIGHT -> false;
            case SYSTEM -> systemPrefersDark();
        };
    }

    static boolean systemPrefersDark() {
        if (System.getProperty("os.name", "").toLowerCase().startsWith("windows")) {
            try {
                return Advapi32Util.registryGetIntValue(WinReg.HKEY_CURRENT_USER,
                        "Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", "AppsUseLightTheme") == 0;
            } catch (RuntimeException | UnsatisfiedLinkError e) {
                return true;
            }
        }
        return true;
    }

    private static void apply(Scene scene, AppSettings s) {
        current = s;
        scene.getStylesheets().setAll(BASE, isDark(s) ? DARK : LIGHT);
        Parent root = scene.getRoot();
        if (root != null) {
            root.setStyle(rootStyle(s));
        }
    }

    static String rootStyle(AppSettings s) {
        double size = 13.0 * s.fontScale;
        StringBuilder sb = new StringBuilder("-fx-font-size: ").append(String.format(java.util.Locale.ROOT, "%.1f", size)).append("px;");
        String accent = s.accentColor;
        if (accent != null && accent.matches("#[0-9a-fA-F]{6}") && !accent.equalsIgnoreCase("#A7E8BC")) {
            // validated hex only, so the inline style cannot be abused
            String a = isDark(s) ? accent : "derive(" + accent + ", -40%)";
            sb.append("-fc-accent: ").append(a).append(";");
            sb.append("-fc-accent-soft: ").append(accent).append("26;");
        }
        return sb.toString();
    }

    public static void styleDialog(DialogPane pane) {
        if (current == null) {
            current = new AppSettings();
        }
        pane.getStylesheets().setAll(BASE, isDark(current) ? DARK : LIGHT);
        pane.setStyle(rootStyle(current));
        pane.setMinWidth(Math.max(pane.getMinWidth(), 460));
        pane.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
    }

    public static ThemeMode mode() {
        return current == null ? ThemeMode.DARK : current.theme;
    }

    public static boolean reducedMotion() {
        return current != null && current.reducedMotion;
    }
}
