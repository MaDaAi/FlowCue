package app.flowcue.platform;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** Parses "Ctrl+Alt+F" style shortcuts into modifier flags and a key name. Platform independent. */
public final class HotkeyParser {
    public record Hotkey(boolean ctrl, boolean alt, boolean shift, boolean win, String key) {
        public String display() {
            StringBuilder sb = new StringBuilder();
            if (ctrl) sb.append("Ctrl+");
            if (alt) sb.append("Alt+");
            if (shift) sb.append("Shift+");
            if (win) sb.append("Win+");
            return sb.append(key).toString();
        }
    }

    /** Combinations FlowCue refuses to take over because the OS or most apps depend on them. */
    private static final Set<String> RESERVED = Set.of("Ctrl+Alt+DELETE", "Alt+F4", "Alt+TAB", "Ctrl+ESCAPE",
            "Ctrl+C", "Ctrl+V", "Ctrl+X", "Ctrl+Z", "Ctrl+A", "Ctrl+S", "Win+L", "Ctrl+Shift+ESCAPE");

    private HotkeyParser() {
    }

    public static Optional<Hotkey> parse(String text) {
        if (text == null || text.isBlank() || text.length() > 40) {
            return Optional.empty();
        }
        boolean ctrl = false, alt = false, shift = false, win = false;
        String key = null;
        for (String raw : text.split("\\+")) {
            String p = raw.strip().toUpperCase(Locale.ROOT);
            switch (p) {
                case "CTRL", "CONTROL" -> ctrl = true;
                case "ALT" -> alt = true;
                case "SHIFT" -> shift = true;
                case "WIN", "META", "SUPER", "CMD" -> win = true;
                default -> {
                    if (key != null || !isKey(p)) {
                        return Optional.empty();
                    }
                    key = p;
                }
            }
        }
        if (key == null || !(ctrl || alt || win)) {
            return Optional.empty(); // require a real modifier so typing is never hijacked
        }
        Hotkey h = new Hotkey(ctrl, alt, shift, win, key);
        if (RESERVED.contains(h.display())) {
            return Optional.empty();
        }
        return Optional.of(h);
    }

    static boolean isKey(String p) {
        return p.matches("[A-Z0-9]") || p.matches("F([1-9]|1[0-9]|2[0-4])") || Set.of("SPACE", "HOME", "END",
                "PAGEUP", "PAGEDOWN", "INSERT", "UP", "DOWN", "LEFT", "RIGHT", "ESCAPE", "TAB", "DELETE").contains(p);
    }

    /** Windows virtual-key code for a parsed key name. */
    public static int virtualKey(String key) {
        if (key.length() == 1) {
            return key.charAt(0); // 'A'-'Z' and '0'-'9' match their VK codes
        }
        if (key.startsWith("F")) {
            return 0x70 + Integer.parseInt(key.substring(1)) - 1;
        }
        return switch (key) {
            case "SPACE" -> 0x20;
            case "PAGEUP" -> 0x21;
            case "PAGEDOWN" -> 0x22;
            case "END" -> 0x23;
            case "HOME" -> 0x24;
            case "LEFT" -> 0x25;
            case "UP" -> 0x26;
            case "RIGHT" -> 0x27;
            case "DOWN" -> 0x28;
            case "INSERT" -> 0x2D;
            case "DELETE" -> 0x2E;
            case "ESCAPE" -> 0x1B;
            case "TAB" -> 0x09;
            default -> throw new IllegalArgumentException(key);
        };
    }
}
