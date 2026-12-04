package dev.nextube.core;

/** A failure that maps to a {@link ReasonCode}. */
public class NextubeException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final ReasonCode reason;

    public NextubeException(ReasonCode reason) {
        super(reason.message());
        this.reason = reason;
    }

    public NextubeException(ReasonCode reason, Throwable cause) {
        super(reason.message(), cause);
        this.reason = reason;
    }

    /** Same reason code, with a specific message (for example which option was wrong). */
    public NextubeException(ReasonCode reason, String message) {
        super(message);
        this.reason = reason;
    }

    public ReasonCode reason() {
        return reason;
    }
}
