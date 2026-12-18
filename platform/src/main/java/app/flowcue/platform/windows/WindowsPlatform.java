package app.flowcue.platform.windows;

import app.flowcue.core.distraction.DistractionMatcher.Foreground;
import app.flowcue.platform.GlobalHotkeys;
import app.flowcue.platform.Platform;
import app.flowcue.platform.StartupManager;
import com.sun.jna.Native;
import com.sun.jna.platform.win32.BaseTSD;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.ptr.IntByReference;

import java.awt.SystemTray;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** Windows adapter using documented Win32 APIs through JNA. Requires no administrator rights. */
public final class WindowsPlatform implements Platform {
    private static final int VK_MEDIA_NEXT_TRACK = 0xB0;
    private static final int VK_MEDIA_PREV_TRACK = 0xB1;
    private static final int VK_MEDIA_PLAY_PAUSE = 0xB3;

    private final User32 user32;
    private final WindowsHotkeys hotkeys;
    private final WindowsStartup startup;

    public WindowsPlatform() {
        this.user32 = User32.INSTANCE; // throws if JNA cannot load; Platforms falls back
        this.hotkeys = new WindowsHotkeys();
        this.startup = new WindowsStartup();
    }

    @Override
    public String name() {
        return "Windows";
    }

    @Override
    public Set<Feature> features() {
        EnumSet<Feature> f = EnumSet.of(Feature.FOREGROUND_APP, Feature.MINIMIZE_WINDOW, Feature.GLOBAL_HOTKEYS,
                Feature.MEDIA_KEYS, Feature.SECURE_CREDENTIALS);
        if (startup.isSupported()) {
            f.add(Feature.LAUNCH_AT_STARTUP);
        }
        try {
            if (SystemTray.isSupported()) {
                f.add(Feature.TRAY);
            }
        } catch (Throwable ignored) {
            // headless
        }
        return f;
    }

    @Override
    public Optional<Foreground> foreground() {
        WinDef.HWND hwnd = user32.GetForegroundWindow();
        if (hwnd == null) {
            return Optional.empty();
        }
        IntByReference pid = new IntByReference();
        user32.GetWindowThreadProcessId(hwnd, pid);
        String name = processName(pid.getValue());
        char[] buf = new char[512];
        int len = user32.GetWindowText(hwnd, buf, buf.length);
        String title = len > 0 ? new String(buf, 0, len) : "";
        return name == null ? Optional.empty() : Optional.of(new Foreground(name, title));
    }

    static String processName(int pid) {
        if (pid <= 0) {
            return null;
        }
        return ProcessHandle.of(pid).flatMap(ph -> ph.info().command())
                .map(c -> Path.of(c).getFileName().toString().toLowerCase(Locale.ROOT))
                .orElse(null);
    }

    @Override
    public boolean minimizeForeground(String processName) {
        WinDef.HWND hwnd = user32.GetForegroundWindow();
        if (hwnd == null || processName == null) {
            return false;
        }
        IntByReference pid = new IntByReference();
        user32.GetWindowThreadProcessId(hwnd, pid);
        if (!processName.equalsIgnoreCase(String.valueOf(processName(pid.getValue())))) {
            return false; // the user already switched away
        }
        return user32.ShowWindow(hwnd, WinUser.SW_MINIMIZE);
    }

    @Override
    public GlobalHotkeys hotkeys() {
        return hotkeys;
    }

    @Override
    public StartupManager startup() {
        return startup;
    }

    @Override
    public boolean sendMediaKey(MediaKey key) {
        int vk = switch (key) {
            case PLAY_PAUSE -> VK_MEDIA_PLAY_PAUSE;
            case NEXT -> VK_MEDIA_NEXT_TRACK;
            case PREVIOUS -> VK_MEDIA_PREV_TRACK;
        };
        WinUser.INPUT[] inputs = (WinUser.INPUT[]) new WinUser.INPUT().toArray(2);
        for (int i = 0; i < 2; i++) {
            inputs[i].type = new WinDef.DWORD(WinUser.INPUT.INPUT_KEYBOARD);
            inputs[i].input.setType("ki");
            inputs[i].input.ki.wVk = new WinDef.WORD(vk);
            inputs[i].input.ki.wScan = new WinDef.WORD(0);
            inputs[i].input.ki.time = new WinDef.DWORD(0);
            inputs[i].input.ki.dwExtraInfo = new BaseTSD.ULONG_PTR(0);
            inputs[i].input.ki.dwFlags = new WinDef.DWORD(i == 0 ? 0 : WinUser.KEYBDINPUT.KEYEVENTF_KEYUP);
        }
        WinDef.DWORD sent = user32.SendInput(new WinDef.DWORD(2), inputs, inputs[0].size());
        return sent.intValue() == 2;
    }

    static int lastError() {
        return Native.getLastError();
    }
}
