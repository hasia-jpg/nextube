package dev.nextube.core;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * At most {@code maxRequests} per key in each fixed time window. In memory and thread-safe. Meant to
 * stop one client from flooding the server, not to be exact: a client can use its allowance at the end of
 * one window and again at the start of the next.
 */
public final class RateLimiter {

    /** When the table grows past this, windows that have ended are dropped so memory stays bounded. */
    static final int PURGE_THRESHOLD = 10_000;

    private record Window(long startNanos, int count) {
    }

    private final int maxRequests;
    private final long windowNanos;
    private final LongSupplier nanoClock;
    private final Map<String, Window> windows = new HashMap<>();

    public RateLimiter(int maxRequests, Duration window) {
        this(maxRequests, window, System::nanoTime);
    }

    RateLimiter(int maxRequests, Duration window, LongSupplier nanoClock) {
        if (maxRequests < 1) {
            throw new IllegalArgumentException("maxRequests must be at least 1");
        }
        this.maxRequests = maxRequests;
        this.windowNanos = window.toNanos();
        this.nanoClock = nanoClock;
    }

    /** True if the request is allowed (and counted); false if the key has used up its allowance. */
    public synchronized boolean tryAcquire(String key) {
        long now = nanoClock.getAsLong();
        if (windows.size() >= PURGE_THRESHOLD) {
            windows.values().removeIf(w -> now - w.startNanos() >= windowNanos);
        }
        Window current = windows.get(key);
        if (current == null || now - current.startNanos() >= windowNanos) {
            windows.put(key, new Window(now, 1));
            return true;
        }
        if (current.count() >= maxRequests) {
            return false;
        }
        windows.put(key, new Window(current.startNanos(), current.count() + 1));
        return true;
    }

    /**
     * True when the key has used up its allowance in the current window. Does not count anything, so it
     * can be asked before deciding whether to spend an attempt.
     */
    public synchronized boolean isExhausted(String key) {
        Window current = windows.get(key);
        return current != null
                && nanoClock.getAsLong() - current.startNanos() < windowNanos
                && current.count() >= maxRequests;
    }

    /** Number of keys currently tracked (for tests and metrics). */
    synchronized int trackedKeys() {
        return windows.size();
    }
}
