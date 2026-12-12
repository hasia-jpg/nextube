package dev.nextube.core;

import java.util.List;
import java.util.Locale;

/**
 * A plain-language reason and a suggested fix for a failed job (port of Python {@code classify_error}).
 * Rules are checked in order; the first match wins.
 */
public record FailureAdvice(String reason, String fix) {

    private record Rule(List<String> needles, String reason, String fix) {
    }

    private static final List<Rule> RULES = List.of(
            new Rule(List.of("nothing could be converted"),
                    "None of the selected files could be converted.",
                    "Check that the files have sound or video (a silent video cannot become an MP3), that they "
                            + "are not damaged, and that the job they came from has not expired."),
            new Rule(List.of("nothing could be saved"),
                    "No code, description or GitHub link could be saved for these videos.",
                    "Open index.csv in the job's files to see why each video failed. Try another language "
                            + "setting, or turn on comment search."),
            new Rule(List.of("no transcripts could be made"),
                    "None of the videos had a transcript we could fetch.",
                    "Open index.csv in the job's files to see why each video failed. Try adding more "
                            + "languages or turning on any language."),
            new Rule(List.of("confirm your age", "age-restricted", "age restricted"),
                    "This video is age restricted.",
                    "Upload a cookies.txt from a signed-in account in Settings, then retry."),
            new Rule(List.of("not a bot", "http error 429", "too many requests"),
                    "YouTube is limiting requests from our servers right now.",
                    "Retry in a few minutes. A cookies.txt in Settings can also help."),
            new Rule(List.of("private video", "this video is private"),
                    "This video is private.", "Only the owner can access it. Try a different video."),
            new Rule(List.of("members-only", "members only", "join this channel"),
                    "This video is for channel members only.",
                    "Upload a cookies.txt from a member account in Settings, then retry."),
            new Rule(List.of("video unavailable", "has been removed", "no longer available", "does not exist"),
                    "This video is unavailable.", "It may have been removed. Try a different video."),
            new Rule(List.of("http error 403", "403: forbidden", "forbidden"),
                    "HTTP 403 Forbidden: YouTube refused the request.",
                    "Retry in a few minutes, or upload a cookies.txt in Settings for member-only streams."),
            new Rule(List.of("ffmpeg", "ffprobe"),
                    "Media processing is temporarily unavailable.",
                    "Retry later. If it keeps failing, contact support."),
            new Rule(List.of("unable to download webpage", "timed out", "connection reset",
                    "network is unreachable"),
                    "Network problem while reaching YouTube.", "Retry in a moment."),
            new Rule(List.of("allowed size"),
                    "This download is larger than the size limit.",
                    "Pick fewer videos or a lower quality and add it again."));

    public static FailureAdvice classify(String message) {
        String lowered = message == null ? "" : message.toLowerCase(Locale.ROOT);
        for (Rule rule : RULES) {
            for (String needle : rule.needles()) {
                if (lowered.contains(needle)) {
                    return new FailureAdvice(rule.reason(), rule.fix());
                }
            }
        }
        return new FailureAdvice("The job failed unexpectedly.",
                "Retry the job. If it keeps failing, check the log for details.");
    }
}
