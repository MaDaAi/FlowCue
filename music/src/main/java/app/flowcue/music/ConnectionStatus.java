package app.flowcue.music;

public record ConnectionStatus(State state, String detail) {
    public enum State { CONNECTED, DISCONNECTED, NEEDS_SETUP, ERROR }

    public static ConnectionStatus connected(String detail) {
        return new ConnectionStatus(State.CONNECTED, detail);
    }

    public static ConnectionStatus disconnected() {
        return new ConnectionStatus(State.DISCONNECTED, "Not connected");
    }

    public boolean isConnected() {
        return state == State.CONNECTED;
    }
}
