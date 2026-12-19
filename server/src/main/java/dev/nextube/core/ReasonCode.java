package dev.nextube.core;

/** Why a request or job item failed, with a plain-language message for the UI. */
public enum ReasonCode {
    INVALID_URL("invalid_url", 400,
            "That doesn't look like a YouTube video, playlist or channel link."),
    INVALID_OPTIONS("invalid_options", 400, "Some download options are not valid."),
    INVALID_COOKIES("invalid_cookies", 400,
            "That file is not a cookies.txt in Netscape format with YouTube or Google cookies."),
    SESSION_REQUIRED("session_required", 400,
            "This request needs a valid session id. Reload the page and try again."),
    ACCESS_REQUIRED("access_required", 401,
            "This site needs an access code. Enter it to continue."),
    RATE_LIMITED("rate_limited", 429, "Too many requests. Please wait a moment and try again."),
    LIMIT_REACHED("limit_reached", 429, "Download limit reached. Please try again later."),
    LINK_EXPIRED("link_expired", 410,
            "This download link has expired. Open the files list again to get a new one."),
    FILE_NOT_FOUND("file_not_found", 404, "That file no longer exists. It may have expired."),
    NO_VIDEOS("no_videos", 422, "No videos were found at that link."),
    PRIVATE("private", 422, "This video is private."),
    UNAVAILABLE("unavailable", 422, "This video is unavailable or has been removed."),
    AGE_RESTRICTED("age_restricted", 422,
            "This video is age-restricted. Upload a cookies.txt in Settings to access it."),
    MEMBERS_ONLY("members_only", 422,
            "This video is for channel members only. Upload a cookies.txt from a member account in Settings."),
    BLOCKED("blocked", 503,
            "YouTube is temporarily blocking our requests. Please try again in a few minutes."),
    TIMEOUT("timeout", 504, "YouTube took too long to respond. Please try again."),
    TOOL_MISSING("tool_missing", 503, "The download service is not available right now."),
    ERROR("error", 502, "Something went wrong while reading this link.");

    private final String code;
    private final int httpStatus;
    private final String message;

    ReasonCode(String code, int httpStatus, String message) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.message = message;
    }

    public String code() {
        return code;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String message() {
        return message;
    }
}
