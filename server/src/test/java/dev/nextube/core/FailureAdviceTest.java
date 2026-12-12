package dev.nextube.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

/** Ported from reference/python-server/tests/test_errors_opts.py (ErrorTests). */
class FailureAdviceTest {

    @Test
    void knownErrors() {
        Map<String, String> cases = Map.of(
                "ERROR: Sign in to confirm your age", "age restricted",
                "HTTP Error 429: Too Many Requests", "limiting requests",
                "ERROR: Private video. Sign in if you've been granted access", "private",
                "Join this channel to get access to members-only content", "channel members",
                "Video unavailable", "unavailable",
                "HTTP Error 403: Forbidden", "403",
                "ffmpeg not found", "Media processing",
                "ERROR: Unable to download webpage: timed out", "Network problem",
                "This download is bigger than the allowed size (2.0 GiB), so it was stopped.", "size limit");
        cases.forEach((message, expected) -> {
            FailureAdvice advice = FailureAdvice.classify(message);
            assertTrue(advice.reason().toLowerCase().contains(expected.toLowerCase()), message);
            assertFalse(advice.fix().isBlank(), message);
        });
    }

    @Test
    void transcriptJobMessagesGetTheirOwnAdvice() {
        // a summary that happens to mention "age restricted" must still get the transcript advice
        FailureAdvice none = FailureAdvice.classify("No transcripts could be made: 2 age restricted, 1 no transcript.");
        assertTrue(none.reason().contains("transcript"), none.reason());
        assertTrue(none.fix().contains("index.csv"));
        FailureAdvice saved = FailureAdvice.classify("Nothing could be saved: 2 nothing found, 1 age restricted.");
        assertTrue(saved.reason().contains("No code"), saved.reason());
        assertTrue(saved.fix().contains("index.csv"));
        FailureAdvice converted = FailureAdvice.classify(
                "Nothing could be converted: a.mp4: this file has no sound to extract.");
        assertTrue(converted.reason().contains("converted"), converted.reason());
        // the block message the transcript runner throws is recognised as rate limiting
        FailureAdvice blocked = FailureAdvice.classify(
                "YouTube refused the requests (HTTP Error 429: Too Many Requests). ERROR: x");
        assertTrue(blocked.reason().toLowerCase().contains("limiting requests"), blocked.reason());
    }

    @Test
    void unknownAndEmptyMessagesGetTheDefault() {
        assertTrue(FailureAdvice.classify("something odd").reason().contains("unexpectedly"));
        assertTrue(FailureAdvice.classify("").reason().contains("unexpectedly"));
        assertTrue(FailureAdvice.classify(null).reason().contains("unexpectedly"));
    }

    @Test
    void earlierRulesWin() {
        // mentions both a bot check and a 403: the "limiting requests" rule comes first
        assertTrue(FailureAdvice.classify("HTTP Error 403 ... not a bot").reason().contains("limiting"));
    }
}
