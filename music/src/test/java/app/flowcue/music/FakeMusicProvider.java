package app.flowcue.music;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Deterministic in-memory provider for tests. Not shipped. */
final class FakeMusicProvider implements MusicProvider {
    PlaybackState state;
    List<Device> devices = new ArrayList<>(List.of(new Device("dev1", "Laptop", "Computer", false, false, 70)));
    List<TrackInfo> recent = new ArrayList<>();
    final List<String> calls = new ArrayList<>();
    MusicException failNext;
    MusicException failAlways;
    Set<MusicCapability> caps = EnumSet.allOf(MusicCapability.class);

    static TrackInfo track(String id, String name) {
        return new TrackInfo("spotify:track:" + id, name, "Artist", "Album", null, 200_000, null);
    }

    private void maybeFail(String op) throws MusicException {
        calls.add(op);
        if (failAlways != null) {
            throw failAlways;
        }
        if (failNext != null) {
            MusicException e = failNext;
            failNext = null;
            throw e;
        }
    }

    @Override
    public String id() {
        return "fake";
    }

    @Override
    public String displayName() {
        return "Fake";
    }

    @Override
    public Set<MusicCapability> capabilities() {
        return caps;
    }

    @Override
    public ConnectionStatus status() {
        return ConnectionStatus.connected("fake");
    }

    @Override
    public Optional<PlaybackState> playbackState() throws MusicException {
        maybeFail("state");
        return Optional.ofNullable(state);
    }

    @Override
    public void resume(String deviceId) throws MusicException {
        maybeFail("resume:" + deviceId);
        if (state == null) {
            throw new MusicException(MusicErrorReason.NO_DEVICE);
        }
        state = new PlaybackState(true, state.track(), state.progressMs(), state.device(), state.contextUri(), false, state.volumePercent());
    }

    @Override
    public void pause() throws MusicException {
        maybeFail("pause");
        if (state != null) {
            state = new PlaybackState(false, state.track(), state.progressMs(), state.device(), state.contextUri(), false, state.volumePercent());
        }
    }

    @Override
    public void setVolume(int percent) throws MusicException {
        maybeFail("volume:" + percent);
        if (state != null) {
            state = new PlaybackState(state.playing(), state.track(), state.progressMs(), state.device(), state.contextUri(), false, percent);
        }
    }

    @Override
    public List<Device> devices() throws MusicException {
        maybeFail("devices");
        return devices;
    }

    @Override
    public void playContext(String contextUri, String offsetTrackUri, Long positionMs, boolean shuffle, String deviceId)
            throws MusicException {
        maybeFail("playContext:" + contextUri + ":" + offsetTrackUri + ":" + positionMs + ":" + shuffle + ":" + deviceId);
        state = new PlaybackState(true, offsetTrackUri == null ? track("x", "X") : new TrackInfo(offsetTrackUri, "T", "A", null, null, 1, null),
                positionMs == null ? 0 : positionMs, devices.isEmpty() ? null : devices.get(0), contextUri, shuffle, 70);
    }

    @Override
    public void playTrack(String trackUri, Long positionMs, String deviceId) throws MusicException {
        maybeFail("playTrack:" + trackUri + ":" + deviceId);
        state = new PlaybackState(true, new TrackInfo(trackUri, "T", "A", null, null, 1, null), 0,
                devices.get(0), null, false, 70);
    }

    @Override
    public List<TrackInfo> recentlyPlayed(int limit) throws MusicException {
        maybeFail("recent");
        return recent;
    }
}
