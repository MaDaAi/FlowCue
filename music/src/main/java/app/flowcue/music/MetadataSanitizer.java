package app.flowcue.music;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/** Validation for untrusted metadata and identifiers received from music services. */
public final class MetadataSanitizer {
    private static final Pattern SPOTIFY_URI = Pattern.compile(
            "spotify:(track|album|playlist|artist|show|episode):[A-Za-z0-9]{1,64}");
    private static final Pattern SPOTIFY_USER_PLAYLIST = Pattern.compile(
            "spotify:user:[A-Za-z0-9._-]{1,64}:(playlist|collection)(:[A-Za-z0-9]{1,64})?");
    private static final Pattern DEVICE_ID = Pattern.compile("[A-Za-z0-9_-]{1,128}");

    private MetadataSanitizer() {
    }

    public static String text(String s, int max) {
        if (s == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder(Math.min(s.length(), max));
        s.codePoints().filter(cp -> !Character.isISOControl(cp) && Character.getType(cp) != Character.FORMAT)
                .limit(max).forEach(sb::appendCodePoint);
        String r = sb.toString().strip();
        return r.isEmpty() ? null : r;
    }

    public static String httpsUrl(String s) {
        if (s == null || s.length() > 500) {
            return null;
        }
        try {
            URI u = URI.create(s);
            return "https".equals(u.getScheme()) && u.getHost() != null ? u.toString() : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static boolean isSpotifyUri(String s) {
        return s != null && (SPOTIFY_URI.matcher(s).matches() || SPOTIFY_USER_PLAYLIST.matcher(s).matches());
    }

    /** Accepts a spotify: URI or an open.spotify.com link and returns the spotify: URI, or null. */
    public static String normalizeSpotifyUri(String input) {
        if (input == null) {
            return null;
        }
        String s = input.strip();
        if (isSpotifyUri(s)) {
            return s;
        }
        try {
            URI u = URI.create(s);
            if (u.getHost() != null && u.getHost().toLowerCase(Locale.ROOT).equals("open.spotify.com")) {
                String[] parts = u.getPath().replaceFirst("^/(intl-[a-z-]+/)?", "").split("/");
                if (parts.length >= 2) {
                    String candidate = "spotify:" + parts[0] + ":" + parts[1];
                    return SPOTIFY_URI.matcher(candidate).matches() ? candidate : null;
                }
            }
        } catch (IllegalArgumentException ignored) {
            // not a URL
        }
        return null;
    }

    public static boolean isDeviceId(String s) {
        return s != null && DEVICE_ID.matcher(s).matches();
    }
}
