package app.flowcue.music.spotify;

import java.net.URI;
import java.util.List;

/**
 * Spotify app configuration. FlowCue ships without a client ID: each user (or distributor)
 * registers a Spotify app and enters its public Client ID. No client secret is ever used; the
 * PKCE flow does not need one.
 */
public record SpotifyConfig(String clientId, int redirectPort, URI accountsBase, URI apiBase) {
    public static final List<String> SCOPES = List.of(
            "user-read-playback-state",
            "user-modify-playback-state",
            "user-read-currently-playing",
            "user-read-recently-played",
            "playlist-read-private");

    public static SpotifyConfig of(String clientId, int port) {
        return new SpotifyConfig(clientId, port, URI.create("https://accounts.spotify.com"),
                URI.create("https://api.spotify.com/v1"));
    }

    public boolean hasClientId() {
        return clientId != null && clientId.matches("[0-9a-zA-Z]{16,64}");
    }

    /** Spotify requires loopback redirects to use the literal IP 127.0.0.1, not "localhost". */
    public String redirectUri() {
        return "http://127.0.0.1:" + redirectPort + "/callback";
    }
}
