package app.flowcue.music.spotify;

import app.flowcue.music.MusicErrorReason;
import app.flowcue.music.MusicException;
import app.flowcue.security.Pkce;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * OAuth 2.0 Authorization Code with PKCE for Spotify.
 *
 * <p>A one-shot HTTP listener is bound to 127.0.0.1 only (never all interfaces) for the duration
 * of a single sign-in, the {@code state} parameter is verified in constant time, and the listener
 * is closed as soon as one valid callback arrives or the attempt times out.
 */
public final class SpotifyAuth {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Duration LOGIN_TIMEOUT = Duration.ofMinutes(5);

    private final SpotifyConfig config;
    private final HttpClient http;

    public SpotifyAuth(SpotifyConfig config, HttpClient http) {
        this.config = config;
        this.http = http;
    }

    /** Builds the authorize URL. Visible for tests. */
    String authorizeUrl(String challenge, String state) {
        Map<String, String> q = new LinkedHashMap<>();
        q.put("client_id", config.clientId());
        q.put("response_type", "code");
        q.put("redirect_uri", config.redirectUri());
        q.put("code_challenge_method", "S256");
        q.put("code_challenge", challenge);
        q.put("state", state);
        q.put("scope", String.join(" ", SpotifyConfig.SCOPES));
        return config.accountsBase() + "/authorize?" + form(q);
    }

    /**
     * Runs the full interactive sign-in. Blocks until done, cancelled, or timed out.
     *
     * @param browser opens the authorize URL in the user's browser
     */
    SpotifyTokens login(Consumer<URI> browser, CompletableFuture<Void> cancel) throws MusicException {
        if (!config.hasClientId()) {
            throw new MusicException(MusicErrorReason.NEEDS_SETUP);
        }
        Pkce.Pair pkce = Pkce.generate();
        String state = Pkce.newState();
        CompletableFuture<String> code = new CompletableFuture<>();
        HttpServer server;
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), config.redirectPort()), 0);
        } catch (BindException e) {
            throw new MusicException(MusicErrorReason.UNKNOWN,
                    "port " + config.redirectPort() + " is in use; change the redirect port in Music settings");
        } catch (IOException e) {
            throw new MusicException(MusicErrorReason.UNKNOWN, "could not start sign-in listener");
        }
        server.createContext("/callback", ex -> handleCallback(ex, state, code));
        server.start();
        try {
            browser.accept(URI.create(authorizeUrl(pkce.challenge(), state)));
            cancel.thenRun(() -> code.completeExceptionally(new MusicException(MusicErrorReason.AUTH_CANCELLED)));
            String authCode;
            try {
                authCode = code.get(LOGIN_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                throw new MusicException(MusicErrorReason.AUTH_CANCELLED, "timed out");
            } catch (ExecutionException e) {
                if (e.getCause() instanceof MusicException me) {
                    throw me;
                }
                throw new MusicException(MusicErrorReason.UNKNOWN);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new MusicException(MusicErrorReason.AUTH_CANCELLED);
            }
            Map<String, String> form = new LinkedHashMap<>();
            form.put("grant_type", "authorization_code");
            form.put("code", authCode);
            form.put("redirect_uri", config.redirectUri());
            form.put("client_id", config.clientId());
            form.put("code_verifier", pkce.verifier());
            return tokenRequest(form, null);
        } finally {
            server.stop(0);
        }
    }

    private void handleCallback(HttpExchange ex, String expectedState, CompletableFuture<String> code) throws IOException {
        try {
            if (!"GET".equals(ex.getRequestMethod())) {
                respond(ex, 405, "Method not allowed");
                return;
            }
            Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
            if (!Pkce.stateMatches(expectedState, q.get("state"))) {
                // Not ours (or forged): ignore without completing, so a stray request can't cancel sign-in.
                respond(ex, 400, "This sign-in link is not valid. Return to FlowCue and try again.");
                return;
            }
            if (q.containsKey("error")) {
                respond(ex, 200, "Spotify sign-in was not completed. You can close this tab.");
                code.completeExceptionally(new MusicException("access_denied".equals(q.get("error"))
                        ? MusicErrorReason.AUTH_CANCELLED : MusicErrorReason.UNKNOWN));
                return;
            }
            String c = q.get("code");
            if (c == null || c.isBlank() || c.length() > 2048) {
                respond(ex, 400, "Missing authorization code.");
                return;
            }
            respond(ex, 200, "FlowCue is connected to Spotify. You can close this tab and return to FlowCue.");
            code.complete(c);
        } finally {
            ex.close();
        }
    }

    private static void respond(HttpExchange ex, int status, String message) throws IOException {
        String html = "<!doctype html><html><head><meta charset=utf-8><title>FlowCue</title>"
                + "<style>body{font-family:system-ui,sans-serif;background:#101216;color:#F5F7FA;display:flex;"
                + "align-items:center;justify-content:center;height:100vh;margin:0}p{max-width:28em;text-align:center}"
                + "</style></head><body><p>" + message + "</p></body></html>";
        byte[] body = html.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        ex.getResponseHeaders().set("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'");
        ex.getResponseHeaders().set("Referrer-Policy", "no-referrer");
        ex.sendResponseHeaders(status, body.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(body);
        }
    }

    SpotifyTokens refresh(String refreshToken) throws MusicException {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("grant_type", "refresh_token");
        form.put("refresh_token", refreshToken);
        form.put("client_id", config.clientId());
        return tokenRequest(form, refreshToken);
    }

    private SpotifyTokens tokenRequest(Map<String, String> form, String previousRefresh) throws MusicException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(config.accountsBase() + "/api/token"))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(form)))
                .build();
        HttpResponse<String> res;
        try {
            res = http.send(req, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new MusicException(MusicErrorReason.NETWORK);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MusicException(MusicErrorReason.NETWORK);
        }
        if (res.statusCode() == 400 || res.statusCode() == 401) {
            // invalid_grant: refresh token revoked or expired; never echo the body (may contain codes)
            throw new MusicException(previousRefresh != null ? MusicErrorReason.REVOKED : MusicErrorReason.UNKNOWN,
                    "token request rejected");
        }
        if (res.statusCode() == 429) {
            throw new MusicException(MusicErrorReason.RATE_LIMITED);
        }
        if (res.statusCode() >= 300) {
            throw new MusicException(MusicErrorReason.SERVICE, "HTTP " + res.statusCode());
        }
        try {
            JsonNode n = JSON.readTree(res.body());
            String access = n.path("access_token").asText(null);
            if (access == null || access.isBlank()) {
                throw new MusicException(MusicErrorReason.SERVICE, "no access token");
            }
            String refresh = n.hasNonNull("refresh_token") ? n.get("refresh_token").asText() : previousRefresh;
            long expiresIn = Math.max(60, Math.min(n.path("expires_in").asLong(3600), 86_400));
            return new SpotifyTokens(access, refresh, Instant.now().plusSeconds(expiresIn - 30),
                    n.path("scope").asText(""));
        } catch (IOException e) {
            throw new MusicException(MusicErrorReason.SERVICE, "unreadable token response");
        }
    }

    static String form(Map<String, String> m) {
        return m.entrySet().stream()
                .map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                .collect(Collectors.joining("&"));
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    static Map<String, String> parseQuery(String raw) {
        Map<String, String> out = new HashMap<>();
        if (raw == null || raw.isEmpty() || raw.length() > 8192) {
            return out;
        }
        for (String part : raw.split("&")) {
            int i = part.indexOf('=');
            String k = URLDecoder.decode(i < 0 ? part : part.substring(0, i), StandardCharsets.UTF_8);
            String v = i < 0 ? "" : URLDecoder.decode(part.substring(i + 1), StandardCharsets.UTF_8);
            out.putIfAbsent(k, v);
        }
        return out;
    }
}
