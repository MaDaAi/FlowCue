package app.flowcue.platform.media;

import app.flowcue.core.python.PythonRunner;
import app.flowcue.music.ConnectionStatus;
import app.flowcue.music.MusicCapability;
import app.flowcue.music.MusicErrorReason;
import app.flowcue.music.MusicException;
import app.flowcue.music.MusicProvider;
import app.flowcue.music.PlaybackState;
import app.flowcue.music.TrackInfo;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Windows media sessions (Global System Media Transport Controls) through the optional Python
 * bridge. Works with any player that publishes a Windows media session, including the Spotify
 * desktop app, without a Spotify developer account. It sees what Windows shows in its media
 * overlay; it has no listening history. Browser sessions are skipped unless chosen explicitly so
 * a video is never resumed by accident.
 */
public final class WindowsMediaSessionProvider implements MusicProvider {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Duration TIMEOUT = Duration.ofSeconds(8);

    public record Session(String appId, boolean playing, String title, String artist) {
        @Override
        public String toString() {
            String app = appId == null ? "Unknown app" : appId.replaceAll("!.*$", "").replaceAll("_[a-z0-9]{13}$", "");
            return app + (title == null ? "" : " - " + title);
        }
    }

    private final PythonRunner python;
    private volatile String preferredAppId;
    private volatile String lastError;

    public WindowsMediaSessionProvider(PythonRunner python, String preferredAppId) {
        this.python = python;
        this.preferredAppId = preferredAppId;
    }

    public void setPreferredAppId(String appId) {
        this.preferredAppId = appId;
    }

    @Override
    public String id() {
        return "system";
    }

    @Override
    public String displayName() {
        return "Windows media session";
    }

    @Override
    public Set<MusicCapability> capabilities() {
        return EnumSet.of(MusicCapability.CONNECTION_STATUS, MusicCapability.PLAYBACK_STATE, MusicCapability.RESUME,
                MusicCapability.PAUSE, MusicCapability.NEXT, MusicCapability.PREVIOUS, MusicCapability.TRACK_METADATA);
    }

    @Override
    public ConnectionStatus status() {
        if (python == null) {
            return new ConnectionStatus(ConnectionStatus.State.NEEDS_SETUP,
                    "Needs Python 3.12+ with the Windows media package. See Troubleshooting.");
        }
        if (lastError != null) {
            return new ConnectionStatus(ConnectionStatus.State.ERROR, lastError);
        }
        return ConnectionStatus.connected("Controls the media app Windows reports"
                + (preferredAppId == null ? "" : " (" + preferredAppId.replaceAll("!.*$", "") + ")"));
    }

    private JsonNode call(String command, ObjectNode input) throws MusicException {
        if (python == null) {
            throw new MusicException(MusicErrorReason.MEDIA_BRIDGE_MISSING);
        }
        PythonRunner.Result r = python.run(command, input, TIMEOUT);
        if (!r.ok()) {
            lastError = r.error();
            String err = r.error() == null ? "" : r.error();
            MusicErrorReason reason = err.contains("No media app") ? MusicErrorReason.NO_DEVICE
                    : err.contains("pip install") || err.contains("only available on Windows")
                    ? MusicErrorReason.MEDIA_BRIDGE_MISSING : MusicErrorReason.UNKNOWN;
            throw new MusicException(reason, reason == MusicErrorReason.UNKNOWN ? err : null);
        }
        lastError = null;
        return r.result();
    }

    private ObjectNode input() {
        ObjectNode n = JSON.createObjectNode();
        if (preferredAppId != null) {
            n.put("appId", preferredAppId);
        }
        return n;
    }

    public List<Session> sessions() throws MusicException {
        List<Session> out = new ArrayList<>();
        JsonNode arr = call("media.sessions", JSON.createObjectNode());
        if (arr != null && arr.isArray()) {
            for (JsonNode s : arr) {
                out.add(new Session(s.path("appId").asText(null), s.path("playing").asBoolean(),
                        s.path("title").asText(null), s.path("artist").asText(null)));
            }
        }
        return out;
    }

    @Override
    public Optional<PlaybackState> playbackState() throws MusicException {
        JsonNode s = call("media.state", input());
        if (s == null || s.isNull()) {
            return Optional.empty();
        }
        TrackInfo t = new TrackInfo(null, s.path("title").asText(null), s.path("artist").asText(null),
                s.path("album").asText(null), null, 0, null);
        return Optional.of(new PlaybackState(s.path("playing").asBoolean(), t, 0, null, null, false, null));
    }

    private void command(String action) throws MusicException {
        ObjectNode in = input();
        in.put("action", action);
        JsonNode r = call("media.command", in);
        if (r != null && !r.path("accepted").asBoolean(true)) {
            throw new MusicException(MusicErrorReason.UNSUPPORTED, "the media app ignored the command");
        }
    }

    @Override
    public void resume(String deviceId) throws MusicException {
        command("play");
    }

    @Override
    public void pause() throws MusicException {
        command("pause");
    }

    @Override
    public void togglePlayPause() throws MusicException {
        command("toggle");
    }

    @Override
    public void next() throws MusicException {
        command("next");
    }

    @Override
    public void previous() throws MusicException {
        command("previous");
    }
}
