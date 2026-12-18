package app.flowcue.security;

import java.util.regex.Pattern;

/** Removes token-like values from text before it reaches logs or the UI. */
public final class Redaction {
    private static final Pattern BEARER = Pattern.compile("(?i)(bearer\\s+)[A-Za-z0-9\\-._~+/]+=*");
    private static final Pattern PARAMS = Pattern.compile(
            "(?i)((?:access_token|refresh_token|code|code_verifier|client_secret)[\"']?\\s*[=:]\\s*[\"']?)[^\"'&\\s,}]+");

    private Redaction() {
    }

    public static String redact(String s) {
        if (s == null) {
            return null;
        }
        String r = BEARER.matcher(s).replaceAll("$1[redacted]");
        return PARAMS.matcher(r).replaceAll("$1[redacted]");
    }
}
