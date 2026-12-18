package app.flowcue.app.desktop;

import app.flowcue.app.AppContext;
import app.flowcue.core.focus.FocusSnapshot;
import app.flowcue.core.focus.FocusState;
import app.flowcue.core.util.Durations;
import javafx.application.Platform;

import java.awt.AWTException;
import java.awt.EventQueue;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;
import java.util.EnumMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * System tray icon (Windows notification area; also macOS menu bar / Linux trays where AWT
 * supports them). The icon colour and tooltip reflect the focus state.
 */
public final class TrayManager {
    private static final Logger LOG = Logger.getLogger(TrayManager.class.getName());

    public interface Actions {
        void openMain();

        void openSettings();

        void toggleWidget();

        void quit();
    }

    private final AppContext ctx;
    private final Actions actions;
    private final Map<IconPainter.Variant, BufferedImage> icons = new EnumMap<>(IconPainter.Variant.class);
    private TrayIcon icon;
    private MenuItem lockIn, takeBreak, resume, end;

    public TrayManager(AppContext ctx, Actions actions) {
        this.ctx = ctx;
        this.actions = actions;
    }

    /** @return false if the platform has no tray (the window then stays the only control surface) */
    public boolean install() {
        try {
            if (!SystemTray.isSupported()) {
                return false;
            }
        } catch (Throwable t) {
            return false;
        }
        EventQueue.invokeLater(() -> {
            try {
                SystemTray tray = SystemTray.getSystemTray();
                int size = Math.max(16, tray.getTrayIconSize().width);
                for (IconPainter.Variant v : IconPainter.Variant.values()) {
                    icons.put(v, IconPainter.paint(size * 2, v));
                }
                PopupMenu menu = new PopupMenu();
                lockIn = item(menu, ctx.settings().lockInLabel, () -> ctx.session.lockIn());
                takeBreak = item(menu, "Take a Break", () -> ctx.session.takeDefaultBreak());
                resume = item(menu, "Resume Focus", () -> ctx.session.resumeFocus());
                end = item(menu, "End Session", () -> ctx.session.endSession());
                menu.addSeparator();
                item(menu, "Play / Pause music", () -> ctx.music.togglePlayPause());
                item(menu, "Show / hide mini player", () -> Platform.runLater(actions::toggleWidget));
                menu.addSeparator();
                item(menu, "Open FlowCue", () -> Platform.runLater(actions::openMain));
                item(menu, "Settings", () -> Platform.runLater(actions::openSettings));
                menu.addSeparator();
                item(menu, "Quit FlowCue", () -> Platform.runLater(actions::quit));
                icon = new TrayIcon(icons.get(IconPainter.Variant.OFF), "FlowCue - Off", menu);
                icon.setImageAutoSize(true);
                icon.addActionListener(e -> Platform.runLater(actions::openMain));
                tray.add(icon);
                ctx.notifier.setDesktopSink((title, text) -> EventQueue.invokeLater(() ->
                        icon.displayMessage(title, text, TrayIcon.MessageType.NONE)));
                updateMenu(FocusState.OFF);
            } catch (AWTException | RuntimeException e) {
                LOG.log(Level.WARNING, "Tray unavailable", e);
            }
        });
        ctx.session.snapshotProperty().addListener((o, a, s) -> update(s));
        return true;
    }

    private static MenuItem item(PopupMenu menu, String label, Runnable r) {
        MenuItem m = new MenuItem(label);
        m.addActionListener(e -> r.run());
        menu.add(m);
        return m;
    }

    private FocusState lastState;
    private long lastTooltipSecond = -1;

    private void update(FocusSnapshot s) {
        if (s == null) {
            return;
        }
        long sec = (s.state() == FocusState.BREAK ? s.currentBreakElapsed() : s.focusElapsed()).toSeconds() / 30;
        if (s.state() == lastState && sec == lastTooltipSecond) {
            return; // avoid needless native updates
        }
        lastState = s.state();
        lastTooltipSecond = sec;
        String tip = switch (s.state()) {
            case OFF -> "FlowCue - Off";
            case FOCUS -> "FlowCue - Focusing " + Durations.human(s.focusElapsed());
            case BREAK -> "FlowCue - On a break" + (s.breakRemaining() == null ? "" : ", " + Durations.human(s.breakRemaining()) + " left");
        };
        IconPainter.Variant v = switch (s.state()) {
            case OFF -> IconPainter.Variant.OFF;
            case FOCUS -> IconPainter.Variant.FOCUS;
            case BREAK -> IconPainter.Variant.BREAK;
        };
        EventQueue.invokeLater(() -> {
            if (icon != null) {
                icon.setImage(icons.get(v));
                icon.setToolTip(tip);
                updateMenu(s.state());
            }
        });
    }

    private void updateMenu(FocusState st) {
        if (lockIn == null) {
            return;
        }
        lockIn.setEnabled(st == FocusState.OFF);
        takeBreak.setEnabled(st == FocusState.FOCUS);
        resume.setEnabled(st == FocusState.BREAK);
        end.setEnabled(st != FocusState.OFF);
    }

    public void remove() {
        EventQueue.invokeLater(() -> {
            if (icon != null) {
                SystemTray.getSystemTray().remove(icon);
                icon = null;
            }
        });
        ctx.notifier.setDesktopSink(null);
    }
}
