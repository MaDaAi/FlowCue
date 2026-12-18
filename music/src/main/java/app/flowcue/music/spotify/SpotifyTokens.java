package app.flowcue.music.spotify;

import java.time.Instant;

/** Access token lives only in memory; the refresh token is persisted through the SecretStore. */
record SpotifyTokens(String accessToken, String refreshToken, Instant expiresAt, String scope) {
    boolean expiringBefore(Instant t) {
        return expiresAt == null || !expiresAt.isAfter(t);
    }

    @Override
    public String toString() {
        return "SpotifyTokens[redacted, expiresAt=" + expiresAt + "]";
    }
}
