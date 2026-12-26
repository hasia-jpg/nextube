package dev.nextube.core;

import java.util.Locale;

/** Turns yt-dlp's error output into a {@link ReasonCode}. */
public final class YtDlpErrors {

    private YtDlpErrors() {
    }

    public static ReasonCode classify(String stderr) {
        if (stderr == null || stderr.isBlank()) {
            return ReasonCode.ERROR;
        }
        String text = stderr.toLowerCase(Locale.ROOT).replace('\u2019', '\'');

        if (text.contains("private video")) {
            return ReasonCode.PRIVATE;
        }
        if (text.contains("confirm your age") || text.contains("age-restricted")) {
            return ReasonCode.AGE_RESTRICTED;
        }
        if (text.contains("members-only") || text.contains("join this channel")) {
            return ReasonCode.MEMBERS_ONLY;
        }
        if (text.contains("http error 429") || text.contains("too many requests")
                || text.contains("not a bot") || text.contains("http error 403")) {
            return ReasonCode.BLOCKED;
        }
        if (text.contains("video unavailable") || text.contains("video is unavailable")
                || text.contains("has been removed")
                || text.contains("this video is not available") || text.contains("does not exist")
                || text.contains("account associated with this video has been terminated")) {
            return ReasonCode.UNAVAILABLE;
        }
        return ReasonCode.ERROR;
    }
}
