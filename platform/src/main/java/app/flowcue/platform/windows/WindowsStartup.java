package app.flowcue.platform.windows;

import app.flowcue.platform.StartupManager;
import com.sun.jna.platform.win32.Advapi32Util;
import com.sun.jna.platform.win32.WinReg;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Per-user "Run" registry entry (HKCU, no admin rights). Only offered for the installed app,
 * because a development run has no stable executable to launch.
 */
final class WindowsStartup implements StartupManager {
    private static final String KEY = "Software\\Microsoft\\Windows\\CurrentVersion\\Run";
    private static final String VALUE = "FlowCue";

    private static Path exe() {
        String p = System.getProperty("jpackage.app-path");
        if (p == null) {
            return null;
        }
        Path path = Path.of(p);
        return Files.isRegularFile(path) ? path : null;
    }

    @Override
    public boolean isSupported() {
        return exe() != null;
    }

    @Override
    public String unsupportedReason() {
        return "Available in the installed version of FlowCue";
    }

    @Override
    public boolean isEnabled() {
        try {
            return Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, KEY, VALUE);
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public boolean setEnabled(boolean enabled, boolean minimized) {
        try {
            if (!enabled) {
                if (isEnabled()) {
                    Advapi32Util.registryDeleteValue(WinReg.HKEY_CURRENT_USER, KEY, VALUE);
                }
                return true;
            }
            Path exe = exe();
            if (exe == null) {
                return false;
            }
            String cmd = "\"" + exe + "\"" + (minimized ? " --minimized" : "");
            Advapi32Util.registrySetStringValue(WinReg.HKEY_CURRENT_USER, KEY, VALUE, cmd);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
