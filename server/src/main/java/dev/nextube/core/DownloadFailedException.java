package dev.nextube.core;

/** A download ended with items that could not be fetched after every retry pass. */
public class DownloadFailedException extends RuntimeException {

    private final ReasonCode reason;
    private final String detail;

    /**
     * @param reason what kind of failure it was, worked out from yt-dlp's last error line
     * @param detail that last error line, or a generic sentence when there was none
     */
    public DownloadFailedException(ReasonCode reason, String detail) {
        super(detail);
        this.reason = reason;
        this.detail = detail;
    }

    public ReasonCode reason() {
        return reason;
    }

    public String detail() {
        return detail;
    }
}
