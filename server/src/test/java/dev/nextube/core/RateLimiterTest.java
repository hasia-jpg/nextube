package dev.nextube.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class RateLimiterTest {

    private static final long SECOND = 1_000_000_000L;

    @Test
    void allowsUpToTheLimitThenBlocks() {
        long[] now = {0};
        RateLimiter limiter = new RateLimiter(3, Duration.ofMinutes(1), () -> now[0]);
        assertTrue(limiter.tryAcquire("a"));
        assertTrue(limiter.tryAcquire("a"));
        assertTrue(limiter.tryAcquire("a"));
        assertFalse(limiter.tryAcquire("a"));
        assertFalse(limiter.tryAcquire("a"));
    }

    @Test
    void theAllowanceComesBackWhenTheWindowEnds() {
        long[] now = {0};
        RateLimiter limiter = new RateLimiter(1, Duration.ofSeconds(10), () -> now[0]);
        assertTrue(limiter.tryAcquire("a"));
        assertFalse(limiter.tryAcquire("a"));
        now[0] = 9 * SECOND;
        assertFalse(limiter.tryAcquire("a"));
        now[0] = 10 * SECOND;
        assertTrue(limiter.tryAcquire("a"));
    }

    @Test
    void keysAreIndependent() {
        long[] now = {0};
        RateLimiter limiter = new RateLimiter(1, Duration.ofMinutes(1), () -> now[0]);
        assertTrue(limiter.tryAcquire("a"));
        assertTrue(limiter.tryAcquire("b"));
        assertFalse(limiter.tryAcquire("a"));
        assertFalse(limiter.tryAcquire("b"));
    }

    @Test
    void finishedWindowsArePurgedSoMemoryStaysBounded() {
        long[] now = {0};
        RateLimiter limiter = new RateLimiter(1, Duration.ofSeconds(10), () -> now[0]);
        for (int i = 0; i < RateLimiter.PURGE_THRESHOLD; i++) {
            limiter.tryAcquire("ip-" + i);
        }
        assertEquals(RateLimiter.PURGE_THRESHOLD, limiter.trackedKeys());
        now[0] = 20 * SECOND;          // every window above has ended
        limiter.tryAcquire("fresh");
        assertEquals(1, limiter.trackedKeys());
    }

    @Test
    void theLimitMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> new RateLimiter(0, Duration.ofMinutes(1)));
    }

    @Test
    void isExhaustedLooksWithoutCountingAndClearsWhenTheWindowEnds() {
        long[] now = {0};
        RateLimiter limiter = new RateLimiter(2, Duration.ofMinutes(1), () -> now[0]);
        assertFalse(limiter.isExhausted("a"), "unknown key");
        assertTrue(limiter.tryAcquire("a"));
        assertFalse(limiter.isExhausted("a"), "one of two used");
        assertFalse(limiter.isExhausted("a"), "asking again must not use an attempt");
        assertTrue(limiter.tryAcquire("a"));
        assertTrue(limiter.isExhausted("a"), "both used");
        assertFalse(limiter.isExhausted("b"), "other keys are independent");
        now[0] = 61 * SECOND;
        assertFalse(limiter.isExhausted("a"), "a new window starts");
        assertTrue(limiter.tryAcquire("a"));
    }
}
