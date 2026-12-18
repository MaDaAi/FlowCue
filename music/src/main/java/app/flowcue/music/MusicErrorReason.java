package app.flowcue.music;

/** Why a music operation failed, each with a message a user can act on. */
public enum MusicErrorReason {
    NOT_CONNECTED("Music service isn't connected. Connect it under Music."),
    NEEDS_SETUP("Add your Spotify Client ID under Music before connecting."),
    MEDIA_BRIDGE_MISSING("The Windows media session needs Python 3.12+ and its media package. See Troubleshooting."),
    AUTH_EXPIRED("Your music sign-in expired. Please reconnect."),
    AUTH_CANCELLED("Sign-in was cancelled."),
    REVOKED("FlowCue's access was revoked. Reconnect to continue."),
    NO_DEVICE("No active playback device. Open Spotify on any device, then try again."),
    PREMIUM_REQUIRED("Controlling playback requires Spotify Premium."),
    NOT_ALLOWLISTED("This Spotify account isn't allowed for this developer app. Add it under Users in the Spotify Developer Dashboard."),
    RATE_LIMITED("Spotify asked FlowCue to slow down. Try again shortly."),
    QUOTA_EXCEEDED("This Spotify developer app reached its request quota. Try again later."),
    NETWORK("Can't reach the music service. Check your connection."),
    SERVICE("The music service had a problem. Try again later."),
    NO_CONTEXT("There's nothing to resume yet. Play something once, or set a focus playlist."),
    UNSUPPORTED("This music source doesn't support that action."),
    FORBIDDEN("The music service refused that action."),
    UNKNOWN("Something went wrong with music playback.");

    private final String userMessage;

    MusicErrorReason(String userMessage) {
        this.userMessage = userMessage;
    }

    public String userMessage() {
        return userMessage;
    }
}
