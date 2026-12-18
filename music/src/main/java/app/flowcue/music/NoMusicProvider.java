package app.flowcue.music;

import java.util.Set;

/** Used when the user chose not to connect music. Focus works normally without it. */
public final class NoMusicProvider implements MusicProvider {
    public static final NoMusicProvider INSTANCE = new NoMusicProvider();

    @Override
    public String id() {
        return "none";
    }

    @Override
    public String displayName() {
        return "No music";
    }

    @Override
    public Set<MusicCapability> capabilities() {
        return Set.of();
    }

    @Override
    public ConnectionStatus status() {
        return new ConnectionStatus(ConnectionStatus.State.DISCONNECTED, "Music is not managed");
    }
}
