package app.flowcue.music.spotify;

import app.flowcue.music.ConnectionStatus;
import app.flowcue.music.Device;
import app.flowcue.music.MetadataSanitizer;
import app.flowcue.music.MusicCapability;
import app.flowcue.music.MusicErrorReason;
import app.flowcue.music.MusicException;
import app.flowcue.music.MusicProvider;
import app.flowcue.music.PlaybackState;
import app.flowcue.music.PlaylistInfo;
import app.flowcue.music.TrackInfo;
import app.flowcue.security.SecretStore;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Official Spotify Web API integration. Requires the user's own Spotify developer Client ID.
 * Playback control requires Spotify Premium (a Spotify rule, reported as PREMIUM_REQUIRED).
 */
public final class SpotifyProvider implements MusicProvider {
    private static final Logger LOG = Logger.getLogger(SpotifyProvider.class.getName());
    private static final ObjectMapper JSON = new ObjectMapper();
    static final String REFRESH_KEY = "spotify.refresh";

    private final SpotifyConfig config;
    private final SecretStore secrets;
    private final HttpClient http;
    private final SpotifyAuth auth;

    private volatile SpotifyTokens tokens;
    private volatile String accountName;
    private volatile Instant rateLimitedUntil = Instant.MIN;
    private volatile ConnectionStatus lastError;

    public SpotifyProvider(SpotifyConfig config, SecretStore secrets) {
        this(config, secrets, HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build());
    }

    SpotifyProvider(SpotifyConfig config, SecretStore secrets, HttpClient http) {
        this.config = config;
        this.secrets = secrets;
        this.http = http;
        this.auth = new SpotifyAuth(config, http);
    }

    @Override
    public String id() {
        return "spotify";
    }

    @Override
    public String displayName() {
        return "Spotify";
    }

    @Override
    public Set<MusicCapability> capabilities() {
        return EnumSet.of(MusicCapability.AUTHENTICATION, MusicCapability.CONNECTION_STATUS,
                MusicCapability.PLAYBACK_STATE, MusicCapability.RECENTLY_PLAYED, MusicCapability.PLAYBACK_CONTEXT,
                MusicCapability.RESUME, MusicCapability.PAUSE, MusicCapability.NEXT, MusicCapability.PREVIOUS,
                MusicCapability.SEEK, MusicCapability.VOLUME, MusicCapability.DEVICE_SELECTION,
                MusicCapability.TRACK_METADATA, MusicCapability.ARTWORK, MusicCapability.PLAYLISTS,
                MusicCapability.PLAY_CONTEXT);
    }

    @Override
    public ConnectionStatus status() {
        if (!config.hasClientId()) {
            return new ConnectionStatus(ConnectionStatus.State.NEEDS_SETUP, MusicErrorReason.NEEDS_SETUP.userMessage());
        }
        if (lastError != null) {
            return lastError;
        }
        if (tokens != null || hasStoredLogin()) {
            return ConnectionStatus.connected(accountName == null ? "Connected" : "Connected as " + accountName);
        }
        return ConnectionStatus.disconnected();
    }

    private boolean hasStoredLogin() {
        try {
            return secrets.get(REFRESH_KEY).isPresent();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Interactive sign-in. Returns the Spotify display name. */
    public String connect(Consumer<URI> browser, CompletableFuture<Void> cancel) throws MusicException {
        SpotifyTokens t = auth.login(browser, cancel);
        storeTokens(t);
        lastError = null;
        try {
            JsonNode me = call("GET", "/me", null).orElseThrow();
            accountName = MetadataSanitizer.text(me.path("display_name").asText(me.path("id").asText("")), 80);
        } catch (MusicException e) {
            LOG.log(Level.INFO, "Connected, but profile lookup failed: " + e.reason());
        }
        return accountName;
    }

    public String grantedScopes() {
        return tokens == null ? null : tokens.scope();
    }

    /** Signs out locally: forgets tokens. (Users revoke app access in their Spotify account page.) */
    public void disconnect() {
        tokens = null;
        accountName = null;
        lastError = null;
        try {
            secrets.delete(REFRESH_KEY);
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not delete stored Spotify credential", e);
        }
    }

    private void storeTokens(SpotifyTokens t) {
        tokens = t;
        if (t.refreshToken() != null) {
            secrets.put(REFRESH_KEY, t.refreshToken());
        }
    }

    private String accessToken() throws MusicException {
        if (!config.hasClientId()) {
            throw new MusicException(MusicErrorReason.NEEDS_SETUP);
        }
        SpotifyTokens t = tokens;
        if (t != null && !t.expiringBefore(Instant.now())) {
            return t.accessToken();
        }
        return refreshNow().accessToken();
    }

    private synchronized SpotifyTokens refreshNow() throws MusicException {
        SpotifyTokens t = tokens;
        if (t != null && !t.expiringBefore(Instant.now())) {
            return t;
        }
        String refresh = t != null && t.refreshToken() != null ? t.refreshToken()
                : secrets.get(REFRESH_KEY).orElseThrow(() -> new MusicException(MusicErrorReason.NOT_CONNECTED));
        try {
            SpotifyTokens fresh = auth.refresh(refresh);
            storeTokens(fresh);
            lastError = null;
            return fresh;
        } catch (MusicException e) {
            if (e.reason() == MusicErrorReason.REVOKED) {
                disconnect();
                lastError = new ConnectionStatus(ConnectionStatus.State.ERROR, MusicErrorReason.REVOKED.userMessage());
            }
            throw e;
        }
    }

    // ------------------------------------------------------------------ HTTP

    private Optional<JsonNode> call(String method, String path, JsonNode body) throws MusicException {
        if (Instant.now().isBefore(rateLimitedUntil)) {
            throw new MusicException(MusicErrorReason.RATE_LIMITED, null,
                    Duration.between(Instant.now(), rateLimitedUntil));
        }
        for (int attempt = 0; attempt < 2; attempt++) {
            HttpResponse<String> res = send(method, path, body, accessToken());
            int sc = res.statusCode();
            if (sc == 401 && attempt == 0) {
                tokens = tokens == null ? null : new SpotifyTokens(null, tokens.refreshToken(), Instant.EPOCH, tokens.scope());
                continue; // refresh once and retry
            }
            if (sc >= 200 && sc < 300) {
                if (res.body() == null || res.body().isBlank()) {
                    return Optional.empty();
                }
                try {
                    return Optional.of(JSON.readTree(res.body()));
                } catch (IOException e) {
                    return Optional.empty(); // some player endpoints return non-JSON text on success
                }
            }
            throw mapError(res);
        }
        throw new MusicException(MusicErrorReason.AUTH_EXPIRED);
    }

    private HttpResponse<String> send(String method, String path, JsonNode body, String token) throws MusicException {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(config.apiBase() + path))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/json");
        if (body != null) {
            b.header("Content-Type", "application/json");
            b.method(method, HttpRequest.BodyPublishers.ofString(body.toString()));
        } else if ("PUT".equals(method) || "POST".equals(method)) {
            b.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            b.method(method, HttpRequest.BodyPublishers.noBody());
        }
        try {
            return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new MusicException(MusicErrorReason.NETWORK);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MusicException(MusicErrorReason.NETWORK);
        }
    }

    MusicException mapError(HttpResponse<String> res) {
        int sc = res.statusCode();
        String body = res.body() == null ? "" : res.body();
        String reason = "";
        String message = "";
        try {
            JsonNode n = JSON.readTree(body);
            JsonNode err = n.path("error");
            reason = err.path("reason").asText(n.path("reason").asText(""));
            message = err.path("message").asText("");
        } catch (IOException | RuntimeException ignored) {
            // non-JSON error
        }
        String lower = (reason + " " + message).toLowerCase();
        if (sc == 429) {
            long secs = res.headers().firstValue("Retry-After").map(v -> {
                try {
                    return Long.parseLong(v.strip());
                } catch (NumberFormatException e) {
                    return 30L;
                }
            }).orElse(30L);
            secs = Math.max(1, Math.min(secs, 3600));
            rateLimitedUntil = Instant.now().plusSeconds(secs);
            return new MusicException(lower.contains("quota_exceeded") ? MusicErrorReason.QUOTA_EXCEEDED
                    : MusicErrorReason.RATE_LIMITED, null, Duration.ofSeconds(secs));
        }
        if (sc == 401) {
            return new MusicException(MusicErrorReason.AUTH_EXPIRED);
        }
        if (sc == 403) {
            if (lower.contains("premium")) {
                return new MusicException(MusicErrorReason.PREMIUM_REQUIRED);
            }
            if (lower.contains("not registered") || lower.contains("developer dashboard")) {
                return new MusicException(MusicErrorReason.NOT_ALLOWLISTED);
            }
            if (lower.contains("restriction") || lower.contains("disallow")) {
                return new MusicException(MusicErrorReason.UNSUPPORTED, "the device refused this command");
            }
            return new MusicException(MusicErrorReason.FORBIDDEN);
        }
        if (sc == 404) {
            return new MusicException(lower.contains("no_active_device") || lower.contains("device")
                    ? MusicErrorReason.NO_DEVICE : MusicErrorReason.NO_CONTEXT);
        }
        if (sc >= 500) {
            return new MusicException(MusicErrorReason.SERVICE, "HTTP " + sc);
        }
        return new MusicException(MusicErrorReason.UNKNOWN, "HTTP " + sc);
    }

    private static String q(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static String deviceParam(String deviceId, boolean first) {
        if (deviceId == null || !MetadataSanitizer.isDeviceId(deviceId)) {
            return "";
        }
        return (first ? "?" : "&") + "device_id=" + q(deviceId);
    }

    // ------------------------------------------------------------------ MusicProvider

    @Override
    public Optional<PlaybackState> playbackState() throws MusicException {
        Optional<JsonNode> n = call("GET", "/me/player?additional_types=track", null);
        return n.map(SpotifyProvider::parseState);
    }

    static PlaybackState parseState(JsonNode n) {
        TrackInfo track = n.hasNonNull("item") ? parseTrack(n.get("item")) : null;
        Device device = n.hasNonNull("device") ? parseDevice(n.get("device")) : null;
        String context = n.path("context").path("uri").asText(null);
        if (context != null && !MetadataSanitizer.isSpotifyUri(context)) {
            context = null;
        }
        return new PlaybackState(n.path("is_playing").asBoolean(false), track, Math.max(0, n.path("progress_ms").asLong(0)),
                device, context, n.path("shuffle_state").asBoolean(false), device == null ? null : device.volumePercent());
    }

    static TrackInfo parseTrack(JsonNode t) {
        String uri = t.path("uri").asText(null);
        if (uri != null && !MetadataSanitizer.isSpotifyUri(uri)) {
            uri = null;
        }
        List<String> artists = new ArrayList<>();
        for (JsonNode a : t.path("artists")) {
            artists.add(a.path("name").asText(""));
        }
        if (artists.isEmpty() && t.has("show")) {
            artists.add(t.path("show").path("name").asText(""));
        }
        JsonNode images = t.path("album").path("images");
        if (images.isMissingNode() || images.isEmpty()) {
            images = t.path("images");
        }
        String art = null;
        for (JsonNode img : images) {
            int w = img.path("width").asInt(0);
            if (art == null || (w > 0 && w <= 320)) {
                art = img.path("url").asText(null);
            }
        }
        return new TrackInfo(uri, t.path("name").asText(""), String.join(", ", artists),
                t.path("album").path("name").asText(null), art, t.path("duration_ms").asLong(0),
                t.path("external_urls").path("spotify").asText(null));
    }

    static Device parseDevice(JsonNode d) {
        String id = d.path("id").asText(null);
        if (id != null && !MetadataSanitizer.isDeviceId(id)) {
            id = null;
        }
        Integer vol = d.hasNonNull("volume_percent") ? Math.max(0, Math.min(100, d.get("volume_percent").asInt())) : null;
        boolean supportsVolume = d.path("supports_volume").asBoolean(true);
        return new Device(id, d.path("name").asText("Device"), d.path("type").asText(null), d.path("is_active").asBoolean(false),
                d.path("is_restricted").asBoolean(false), supportsVolume ? vol : null);
    }

    @Override
    public void resume(String deviceId) throws MusicException {
        call("PUT", "/me/player/play" + deviceParam(deviceId, true), null);
    }

    @Override
    public void pause() throws MusicException {
        call("PUT", "/me/player/pause", null);
    }

    @Override
    public void next() throws MusicException {
        call("POST", "/me/player/next", null);
    }

    @Override
    public void previous() throws MusicException {
        call("POST", "/me/player/previous", null);
    }

    @Override
    public void seek(long positionMs) throws MusicException {
        call("PUT", "/me/player/seek?position_ms=" + Math.max(0, positionMs), null);
    }

    @Override
    public void setVolume(int percent) throws MusicException {
        call("PUT", "/me/player/volume?volume_percent=" + Math.max(0, Math.min(100, percent)), null);
    }

    @Override
    public List<Device> devices() throws MusicException {
        List<Device> out = new ArrayList<>();
        call("GET", "/me/player/devices", null).ifPresent(n -> {
            for (JsonNode d : n.path("devices")) {
                out.add(parseDevice(d));
            }
        });
        return out;
    }

    @Override
    public void playContext(String contextUri, String offsetTrackUri, Long positionMs, boolean shuffle, String deviceId)
            throws MusicException {
        if (!MetadataSanitizer.isSpotifyUri(contextUri)) {
            throw new MusicException(MusicErrorReason.NO_CONTEXT, "not a Spotify playlist or album link");
        }
        if (shuffle) {
            try {
                call("PUT", "/me/player/shuffle?state=true" + deviceParam(deviceId, false), null);
            } catch (MusicException e) {
                if (e.reason() != MusicErrorReason.NO_DEVICE) {
                    throw e;
                }
            }
        }
        ObjectNode body = JSON.createObjectNode();
        body.put("context_uri", contextUri);
        if (offsetTrackUri != null && MetadataSanitizer.isSpotifyUri(offsetTrackUri) && !contextUri.contains(":artist:")) {
            body.putObject("offset").put("uri", offsetTrackUri);
        }
        if (positionMs != null && positionMs > 0) {
            body.put("position_ms", positionMs);
        }
        call("PUT", "/me/player/play" + deviceParam(deviceId, true), body);
    }

    @Override
    public void playTrack(String trackUri, Long positionMs, String deviceId) throws MusicException {
        if (!MetadataSanitizer.isSpotifyUri(trackUri)) {
            throw new MusicException(MusicErrorReason.NO_CONTEXT);
        }
        ObjectNode body = JSON.createObjectNode();
        ArrayNode uris = body.putArray("uris");
        uris.add(trackUri);
        if (positionMs != null && positionMs > 0) {
            body.put("position_ms", positionMs);
        }
        call("PUT", "/me/player/play" + deviceParam(deviceId, true), body);
    }

    @Override
    public List<TrackInfo> recentlyPlayed(int limit) throws MusicException {
        int l = Math.max(1, Math.min(limit, 50));
        List<TrackInfo> out = new ArrayList<>();
        call("GET", "/me/player/recently-played?limit=" + l, null).ifPresent(n -> {
            for (JsonNode item : n.path("items")) {
                out.add(parseTrack(item.path("track")));
            }
        });
        return out;
    }

    @Override
    public List<PlaylistInfo> playlists() throws MusicException {
        List<PlaylistInfo> out = new ArrayList<>();
        call("GET", "/me/playlists?limit=50", null).ifPresent(n -> {
            for (JsonNode p : n.path("items")) {
                String uri = p.path("uri").asText(null);
                if (MetadataSanitizer.isSpotifyUri(uri)) {
                    out.add(new PlaylistInfo(uri, p.path("name").asText(""), p.path("owner").path("display_name").asText(null),
                            p.path("tracks").path("total").asInt(0)));
                }
            }
        });
        return out;
    }
}
