package app.flowcue.core.model;

import java.util.regex.Pattern;

/** Shared input validation for user-entered and externally sourced text. */
public final class Validation {
    private static final Pattern HEX_COLOR = Pattern.compile("#[0-9a-fA-F]{6}");

    private Validation() {
    }

    public static String requireName(String value, String field, int max) {
        String v = clean(value);
        if (v == null || v.isEmpty()) {
            throw new IllegalArgumentException(field + " is required");
        }
        if (v.length() > max) {
            throw new IllegalArgumentException(field + " must be at most " + max + " characters");
        }
        return v;
    }

    public static String optionalText(String value, int max) {
        String v = clean(value);
        if (v == null || v.isEmpty()) {
            return null;
        }
        return v.length() > max ? v.substring(0, max) : v;
    }

    public static String optionalColor(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.strip();
        if (!HEX_COLOR.matcher(v).matches()) {
            throw new IllegalArgumentException("Color must look like #A7E8BC");
        }
        return v.toUpperCase(java.util.Locale.ROOT);
    }

    /** Strips control characters (except none) and surrounding whitespace. */
    public static String clean(String value) {
        if (value == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder(value.length());
        value.codePoints().filter(cp -> !Character.isISOControl(cp)).forEach(sb::appendCodePoint);
        return sb.toString().strip();
    }
}
