package app.flowcue.platform;

import app.flowcue.music.MusicCapability;
import app.flowcue.platform.media.MediaKeysProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class PlatformTest {

    @Test
    void parsesShortcuts() {
        var h = HotkeyParser.parse("ctrl + alt + f").orElseThrow();
        assertTrue(h.ctrl() && h.alt() && !h.shift());
        assertEquals("F", h.key());
        assertEquals("Ctrl+Alt+F", h.display());
        assertEquals('F', HotkeyParser.virtualKey("F"));
        assertEquals(0x70, HotkeyParser.virtualKey("F1"));
        assertEquals(0x7B, HotkeyParser.virtualKey("F12"));
    }

    @Test
    void rejectsUnsafeOrInvalidShortcuts() {
        assertTrue(HotkeyParser.parse("F").isEmpty(), "needs a modifier");
        assertTrue(HotkeyParser.parse("Shift+F").isEmpty(), "shift alone would hijack typing");
        assertTrue(HotkeyParser.parse("Alt+F4").isEmpty(), "reserved");
        assertTrue(HotkeyParser.parse("Ctrl+C").isEmpty(), "reserved");
        assertTrue(HotkeyParser.parse("Ctrl+Alt+F+G").isEmpty());
        assertTrue(HotkeyParser.parse("Ctrl+Banana").isEmpty());
        assertTrue(HotkeyParser.parse(null).isEmpty());
    }

    @Test
    void mediaKeysNeverClaimStateOrExplicitPlayPause() {
        MediaKeysProvider p = new MediaKeysProvider(Platforms.current());
        assertFalse(p.supports(MusicCapability.PLAYBACK_STATE));
        assertFalse(p.supports(MusicCapability.RESUME));
        assertFalse(p.supports(MusicCapability.PAUSE));
    }

    @Test
    void genericPlatformReportsUnsupported() {
        GenericPlatform g = new GenericPlatform();
        assertTrue(g.foreground().isEmpty());
        assertFalse(g.hotkeys().isSupported());
        assertFalse(g.hotkeys().register(Map.of("a", "Ctrl+Alt+F"), x -> { }).isEmpty());
        assertFalse(g.startup().isSupported());
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void windowsHotkeysRegisterAndDetectConflicts() {
        Platform p = Platforms.current();
        assertEquals("Windows", p.name());
        AtomicReference<String> fired = new AtomicReference<>();
        // An unusual combination should be free; registering the same one twice from two
        // registrations is impossible because register() replaces the previous set.
        Map<String, String> failures = p.hotkeys().register(Map.of("toggleFocus", "Ctrl+Alt+Shift+F11", "bad", "Q"), fired::set);
        assertFalse(failures.containsKey("toggleFocus"), String.valueOf(failures));
        assertTrue(failures.containsKey("bad"));
        p.hotkeys().unregisterAll();
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void windowsForegroundDetectionDoesNotThrow() {
        Platform p = Platforms.current();
        assertDoesNotThrow(p::foreground);
        assertFalse(p.startup().isSupported(), "dev runs have no installed exe");
    }
}
