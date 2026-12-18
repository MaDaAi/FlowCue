package app.flowcue.platform.media;

import app.flowcue.music.ConnectionStatus;
import app.flowcue.music.MusicCapability;
import app.flowcue.music.MusicErrorReason;
import app.flowcue.music.MusicException;
import app.flowcue.music.MusicProvider;
import app.flowcue.platform.Platform;

import java.util.EnumSet;
import java.util.Set;

/**
 * Basic control of whatever app owns media playback, by sending the keyboard media keys.
 * Media keys can only toggle, and cannot tell whether anything is playing, so this provider does
 * not claim RESUME/PAUSE: FlowCue never toggles automatically on Lock In or breaks with it,
 * because a toggle could stop music the user wanted. It powers the manual player buttons.
 */
public final class MediaKeysProvider implements MusicProvider {
    private final Platform platform;

    public MediaKeysProvider(Platform platform) {
        this.platform = platform;
    }

    @Override
    public String id() {
        return "mediakeys";
    }

    @Override
    public String displayName() {
        return "Media keys";
    }

    @Override
    public Set<MusicCapability> capabilities() {
        return platform.supports(Platform.Feature.MEDIA_KEYS)
                ? EnumSet.of(MusicCapability.NEXT, MusicCapability.PREVIOUS) : EnumSet.noneOf(MusicCapability.class);
    }

    @Override
    public ConnectionStatus status() {
        return platform.supports(Platform.Feature.MEDIA_KEYS)
                ? ConnectionStatus.connected("Sends media keys to your active player")
                : new ConnectionStatus(ConnectionStatus.State.ERROR, "Media keys aren't supported on this platform");
    }

    private void send(Platform.MediaKey k) throws MusicException {
        if (!platform.sendMediaKey(k)) {
            throw new MusicException(MusicErrorReason.UNSUPPORTED);
        }
    }

    @Override
    public void togglePlayPause() throws MusicException {
        send(Platform.MediaKey.PLAY_PAUSE);
    }

    @Override
    public void next() throws MusicException {
        send(Platform.MediaKey.NEXT);
    }

    @Override
    public void previous() throws MusicException {
        send(Platform.MediaKey.PREVIOUS);
    }
}
