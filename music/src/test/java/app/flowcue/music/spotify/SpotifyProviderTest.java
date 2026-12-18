package app.flowcue.music.spotify;

import app.flowcue.music.MusicErrorReason;
import app.flowcue.music.MusicException;
import app.flowcue.music.PlaybackState;
import app.flowcue.security.MemorySecretStore;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the real HTTP code against a local fake of the Spotify endpoints (mocked integration,
 * no network access to Spotify).
 */
class SpotifyProviderTest {
    record Canned(int status, String body, Map<String, String> headers) {
        static Canned ok(String body) {
            return new Canned(200, body, Map.of());
        }
    }

    HttpServer server;
    final Deque<Canned> apiResponses = new ArrayDeque<>();
    final Deque<Canned> tokenResponses = new ArrayDeque<>();
    final List<String> apiLog = Collections.synchronizedList(new ArrayList<>());
    final List<String> tokenLog = Collections.synchronizedList(new ArrayList<>());
    final List<String> authHeaders = Collections.synchronizedList(new ArrayList<>());
    MemorySecretStore secrets;
    SpotifyConfig config;
    HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/v1", ex -> {
            apiLog.add(ex.getRequestMethod() + " " + ex.getRequestURI().toString().substring(3)
                    + " " + new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            authHeaders.add(ex.getRequestHeaders().getFirst("Authorization"));
            reply(ex, apiResponses.isEmpty() ? new Canned(204, "", Map.of()) : apiResponses.poll());
        });
        server.createContext("/api/token", ex -> {
            tokenLog.add(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            reply(ex, tokenResponses.isEmpty() ? Canned.ok("{\"access_token\":\"AT2\",\"expires_in\":3600}") : tokenResponses.poll());
        });
        server.start();
        URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        config = new SpotifyConfig("0123456789abcdef0123456789abcdef", freePort(), base, URI.create(base + "/v1"));
        secrets = new MemorySecretStore();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    static int freePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
            return s.getLocalPort();
        }
    }

    static void reply(HttpExchange ex, Canned c) throws IOException {
        c.headers().forEach((k, v) -> ex.getResponseHeaders().set(k, v));
        byte[] b = c.body().getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(c.status(), b.length == 0 ? -1 : b.length);
        if (b.length > 0) {
            ex.getResponseBody().write(b);
        }
        ex.close();
    }

    SpotifyProvider signedIn() {
        secrets.put(SpotifyProvider.REFRESH_KEY, "RT1");
        return new SpotifyProvider(config, secrets, http);
    }

    @Test
    void needsClientId() {
        SpotifyProvider p = new SpotifyProvider(SpotifyConfig.of(null, 8765), secrets, http);
        assertEquals("NEEDS_SETUP", p.status().state().name());
        MusicException e = assertThrows(MusicException.class, p::pause);
        assertEquals(MusicErrorReason.NEEDS_SETUP, e.reason());
    }

    @Test
    void notConnectedWithoutRefreshToken() {
        SpotifyProvider p = new SpotifyProvider(config, secrets, http);
        assertEquals(MusicErrorReason.NOT_CONNECTED, assertThrows(MusicException.class, p::pause).reason());
    }

    @Test
    void refreshesTokenAndParsesPlaybackState() throws Exception {
        apiResponses.add(Canned.ok("""
                {"is_playing":true,"progress_ms":61000,"shuffle_state":false,
                 "device":{"id":"abc123","name":"Desk","type":"Computer","is_active":true,"volume_percent":55,"supports_volume":true},
                 "context":{"uri":"spotify:playlist:PL1"},
                 "item":{"uri":"spotify:track:T1","name":"Song","duration_ms":180000,
                   "artists":[{"name":"A"},{"name":"B"}],
                   "album":{"name":"Alb","images":[{"url":"https://i.scdn.co/image/big","width":640},{"url":"https://i.scdn.co/image/med","width":300}]},
                   "external_urls":{"spotify":"https://open.spotify.com/track/T1"}}}
                """));
        PlaybackState s = signedIn().playbackState().orElseThrow();
        assertTrue(s.playing());
        assertEquals("Song", s.track().name());
        assertEquals("A, B", s.track().artists());
        assertEquals("https://i.scdn.co/image/med", s.track().artworkUrl());
        assertEquals("spotify:playlist:PL1", s.contextUri());
        assertEquals(55, s.volumePercent());
        assertEquals(1, tokenLog.size());
        assertTrue(tokenLog.get(0).contains("grant_type=refresh_token"));
        assertTrue(tokenLog.get(0).contains("client_id="));
        assertFalse(tokenLog.get(0).contains("client_secret"), "PKCE public client never sends a secret");
        assertEquals("Bearer AT2", authHeaders.get(0));
    }

    @Test
    void nothingPlayingIsEmpty() throws Exception {
        apiResponses.add(new Canned(204, "", Map.of()));
        assertTrue(signedIn().playbackState().isEmpty());
    }

    @Test
    void rotatedRefreshTokenIsStored() throws Exception {
        tokenResponses.add(Canned.ok("{\"access_token\":\"AT\",\"refresh_token\":\"RT2\",\"expires_in\":3600}"));
        signedIn().pause();
        assertEquals("RT2", secrets.get(SpotifyProvider.REFRESH_KEY).orElseThrow());
    }

    @Test
    void expired401RefreshesOnceAndRetries() throws Exception {
        tokenResponses.add(Canned.ok("{\"access_token\":\"OLD\",\"expires_in\":3600}"));
        tokenResponses.add(Canned.ok("{\"access_token\":\"NEW\",\"expires_in\":3600}"));
        apiResponses.add(new Canned(401, "{\"error\":{\"status\":401,\"message\":\"The access token expired\"}}", Map.of()));
        apiResponses.add(new Canned(204, "", Map.of()));
        signedIn().pause();
        assertEquals(List.of("Bearer OLD", "Bearer NEW"), authHeaders);
    }

    @Test
    void revokedRefreshTokenDisconnects() {
        tokenResponses.add(new Canned(400, "{\"error\":\"invalid_grant\"}", Map.of()));
        SpotifyProvider p = signedIn();
        assertEquals(MusicErrorReason.REVOKED, assertThrows(MusicException.class, p::pause).reason());
        assertTrue(secrets.get(SpotifyProvider.REFRESH_KEY).isEmpty());
        assertEquals("ERROR", p.status().state().name());
    }

    @Test
    void mapsPremiumNoDeviceAllowlistAndRateLimit() throws Exception {
        SpotifyProvider p = signedIn();
        apiResponses.add(new Canned(403, "{\"error\":{\"status\":403,\"message\":\"Player command failed: Premium required\",\"reason\":\"PREMIUM_REQUIRED\"}}", Map.of()));
        assertEquals(MusicErrorReason.PREMIUM_REQUIRED, assertThrows(MusicException.class, () -> p.resume(null)).reason());
        apiResponses.add(new Canned(404, "{\"error\":{\"status\":404,\"message\":\"Player command failed: No active device found\",\"reason\":\"NO_ACTIVE_DEVICE\"}}", Map.of()));
        assertEquals(MusicErrorReason.NO_DEVICE, assertThrows(MusicException.class, () -> p.resume(null)).reason());
        apiResponses.add(new Canned(403, "{\"error\":{\"status\":403,\"message\":\"User not registered in the Developer Dashboard\"}}", Map.of()));
        assertEquals(MusicErrorReason.NOT_ALLOWLISTED, assertThrows(MusicException.class, () -> p.resume(null)).reason());
        apiResponses.add(new Canned(429, "{\"error\":{\"status\":429,\"message\":\"API rate limit exceeded\"}}", Map.of("Retry-After", "7")));
        MusicException rl = assertThrows(MusicException.class, () -> p.resume(null));
        assertEquals(MusicErrorReason.RATE_LIMITED, rl.reason());
        assertEquals(7, rl.retryAfter().getSeconds());
        int before = apiLog.size();
        assertThrows(MusicException.class, p::pause);
        assertEquals(before, apiLog.size(), "no request sent while rate limited");
    }

    @Test
    void quotaExceededIsDistinct() {
        SpotifyProvider p = signedIn();
        apiResponses.add(new Canned(429, "{\"error\":{\"status\":429,\"reason\":\"QUOTA_EXCEEDED\"}}", Map.of("Retry-After", "60")));
        assertEquals(MusicErrorReason.QUOTA_EXCEEDED, assertThrows(MusicException.class, () -> p.resume(null)).reason());
    }

    @Test
    void playContextSendsOffsetAndDevice() throws Exception {
        signedIn().playContext("spotify:playlist:PL9", "spotify:track:T9", 5000L, false, "dev_1");
        String last = apiLog.get(apiLog.size() - 1);
        assertTrue(last.startsWith("PUT /me/player/play?device_id=dev_1"), last);
        assertTrue(last.contains("\"context_uri\":\"spotify:playlist:PL9\""));
        assertTrue(last.contains("\"offset\":{\"uri\":\"spotify:track:T9\"}"));
        assertTrue(last.contains("\"position_ms\":5000"));
    }

    @Test
    void rejectsInvalidUrisAndDeviceIds() throws Exception {
        SpotifyProvider p = signedIn();
        assertThrows(MusicException.class, () -> p.playContext("javascript:x", null, null, false, null));
        p.resume("bad id&x=1");
        assertEquals("PUT /me/player/play ", apiLog.get(apiLog.size() - 1), "invalid device id dropped");
    }

    @Test
    void networkFailureIsReported() {
        server.stop(0);
        SpotifyProvider p = signedIn();
        assertEquals(MusicErrorReason.NETWORK, assertThrows(MusicException.class, p::pause).reason());
    }

    @Test
    void fullPkceLoginFlow() throws Exception {
        tokenResponses.add(Canned.ok("{\"access_token\":\"AT\",\"refresh_token\":\"RT\",\"expires_in\":3600,\"scope\":\"user-read-playback-state\"}"));
        apiResponses.add(Canned.ok("{\"display_name\":\"Sam\",\"id\":\"sam1\"}"));
        SpotifyProvider p = new SpotifyProvider(config, secrets, http);
        AtomicReference<URI> opened = new AtomicReference<>();
        String name = p.connect(uri -> {
            opened.set(uri);
            Map<String, String> q = SpotifyAuth.parseQuery(uri.getRawQuery());
            assertEquals("S256", q.get("code_challenge_method"));
            assertEquals("http://127.0.0.1:" + config.redirectPort() + "/callback", q.get("redirect_uri"));
            CompletableFuture.runAsync(() -> {
                try {
                    // a forged callback with the wrong state is rejected and does not end sign-in
                    HttpResponse<String> bad = http.send(HttpRequest.newBuilder(URI.create(q.get("redirect_uri")
                            + "?code=EVIL&state=wrong")).build(), HttpResponse.BodyHandlers.ofString());
                    assertEquals(400, bad.statusCode());
                    http.send(HttpRequest.newBuilder(URI.create(q.get("redirect_uri") + "?code=GOOD&state="
                            + q.get("state"))).build(), HttpResponse.BodyHandlers.ofString());
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
        }, new CompletableFuture<>());
        assertEquals("Sam", name);
        assertNotNull(opened.get());
        assertTrue(tokenLog.get(0).contains("code=GOOD"));
        assertTrue(tokenLog.get(0).contains("code_verifier="));
        assertEquals("RT", secrets.get(SpotifyProvider.REFRESH_KEY).orElseThrow());
        assertTrue(p.status().isConnected());
        p.disconnect();
        assertTrue(secrets.get(SpotifyProvider.REFRESH_KEY).isEmpty());
    }

    @Test
    void loginCanBeCancelledAndDenied() {
        SpotifyProvider p = new SpotifyProvider(config, secrets, http);
        CompletableFuture<Void> cancel = new CompletableFuture<>();
        MusicException e = assertThrows(MusicException.class, () -> p.connect(uri -> cancel.complete(null), cancel));
        assertEquals(MusicErrorReason.AUTH_CANCELLED, e.reason());

        MusicException denied = assertThrows(MusicException.class, () -> p.connect(uri -> {
            Map<String, String> q = SpotifyAuth.parseQuery(uri.getRawQuery());
            CompletableFuture.runAsync(() -> {
                try {
                    http.send(HttpRequest.newBuilder(URI.create(q.get("redirect_uri") + "?error=access_denied&state="
                            + q.get("state"))).build(), HttpResponse.BodyHandlers.ofString());
                } catch (Exception ex) {
                    throw new RuntimeException(ex);
                }
            });
        }, new CompletableFuture<>()));
        assertEquals(MusicErrorReason.AUTH_CANCELLED, denied.reason());
    }
}
