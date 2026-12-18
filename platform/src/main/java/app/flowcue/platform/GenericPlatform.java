package app.flowcue.platform;

import app.flowcue.core.distraction.DistractionMatcher.Foreground;

import java.awt.SystemTray;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Fallback for macOS and Linux until native adapters exist (see docs/PLATFORM_SUPPORT.md).
 * Focus, breaks, Spotify, local audio, history and the tray (where the desktop supports it) work;
 * OS-level features report themselves as unsupported.
 */
public final class GenericPlatform implements Platform {
    @Override
    public String name() {
        return System.getProperty("os.name", "Unknown");
    }

    @Override
    public Set<Feature> features() {
        EnumSet<Feature> f = EnumSet.noneOf(Feature.class);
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
        return Optional.empty();
    }

    @Override
    public boolean minimizeForeground(String processName) {
        return false;
    }

    @Override
    public GlobalHotkeys hotkeys() {
        return GlobalHotkeys.UNSUPPORTED;
    }

    @Override
    public StartupManager startup() {
        return StartupManager.UNSUPPORTED;
    }

    @Override
    public boolean sendMediaKey(MediaKey key) {
        return false;
    }
}
