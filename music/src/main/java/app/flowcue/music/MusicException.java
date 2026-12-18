package app.flowcue.music;

import java.time.Duration;

public final class MusicException extends Exception {
    private final MusicErrorReason reason;
    private final Duration retryAfter;

    public MusicException(MusicErrorReason reason) {
        this(reason, null, null);
    }

    public MusicException(MusicErrorReason reason, String detail) {
        this(reason, detail, null);
    }

    public MusicException(MusicErrorReason reason, String detail, Duration retryAfter) {
        super(detail == null ? reason.userMessage() : reason.userMessage() + " (" + detail + ")");
        this.reason = reason;
        this.retryAfter = retryAfter;
    }

    public MusicErrorReason reason() {
        return reason;
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
