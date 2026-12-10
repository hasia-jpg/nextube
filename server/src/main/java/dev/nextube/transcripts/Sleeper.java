package dev.nextube.transcripts;

import dev.nextube.core.JobInterruptedException;
import java.util.function.BooleanSupplier;

/** Waits between videos. A seam so tests do not really wait. */
@FunctionalInterface
public interface Sleeper {

    /**
     * @throws JobInterruptedException if {@code shouldStop} turned true while waiting
     */
    void sleep(long millis, BooleanSupplier shouldStop);

    /** Sleeps in short steps so pausing or cancelling a job is noticed within a fraction of a second. */
    Sleeper REAL = (millis, shouldStop) -> {
        long end = System.nanoTime() + millis * 1_000_000L;
        while (true) {
            if (shouldStop.getAsBoolean()) {
                throw new JobInterruptedException();
            }
            long left = (end - System.nanoTime()) / 1_000_000L;
            if (left <= 0) {
                return;
            }
            try {
                Thread.sleep(Math.min(left, 200));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new JobInterruptedException();
            }
        }
    };
}
