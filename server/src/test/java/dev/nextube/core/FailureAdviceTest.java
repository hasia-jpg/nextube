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
