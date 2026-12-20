package dev.nextube.download;

import dev.nextube.core.ReasonCode;

/**
 * The retry loop shared by the runners that fetch one video at a time (transcripts, code). A temporary
 * failure (YouTube blocking, a timeout, a generic error) is tried again after a pause that doubles each
 * time up to {@link #MAX_BACKOFF_MILLIS}; a permanent one (private, unavailable, ...) ends the loop at once.
 * The wait can be interrupted, so pausing or cancelling a job is noticed immediately.
 */
public final class Retries {

    /** The longest pause between two attempts at one video. */
    public static final long MAX_BACKOFF_MILLIS = 30_000;

    private Retries() {
    }

    /** What one attempt throws when it fails, with the reason that decides whether to try again. */
    public static final class Failure extends RuntimeException {
        public final ReasonCode reason;

        public Failure(ReasonCode reason, String detail) {
            super(detail, null, false, false);
            this.reason = reason;
        }
    }

    /** One try. Returns the value, or throws {@link Failure}. */
    @FunctionalInterface
    public interface Attempt<T> {
        T run();
    }

    /**
     * How the loop ended: either {@code value} is set, or {@code reason} and {@code detail} say why it
     * gave up (the last failure).
     */
    public static final class Outcome<T> {
        public final T value;
        public final ReasonCode reason;
        public final String detail;

        private Outcome(T value, ReasonCode reason, String detail) {
            this.value = value;
            this.reason = reason;
            this.detail = detail;
        }

        public boolean succeeded() {
            return reason == null;
        }
    }

    public static boolean isTemporary(ReasonCode reason) {
        return reason == ReasonCode.BLOCKED || reason == ReasonCode.TIMEOUT || reason == ReasonCode.ERROR;
    }

    /**
     * Runs {@code attempt} up to {@code retries + 1} times.
     *
     * @param logPrefix  starts each "trying again" line in the job log, such as {@code "[transcripts]"}
     * @param delayMillis the base pause; the n-th wait is {@code delayMillis * 2^n}, capped
     */
    public static <T> Outcome<T> run(int retries, long delayMillis, String logPrefix, DownloadContext ctx,
                                     Sleeper sleeper, Attempt<T> attempt) {
        Failure last = null;
        for (int n = 0; n <= retries; n++) {
            try {
                return new Outcome<>(attempt.run(), null, null);
            } catch (Failure f) {
                last = f;
                if (!isTemporary(f.reason) || n == retries) {
                    break;
                }
                long wait = Math.min(MAX_BACKOFF_MILLIS, delayMillis * (1L << (n + 1)));
                ctx.log(logPrefix + " " + f.reason.code() + "; trying again in " + Math.max(1, wait / 1000)
                        + " s (" + (n + 1) + "/" + retries + ")");
                sleeper.sleep(wait, ctx::shouldStop);
            }
        }
        return new Outcome<>(null, last.reason, last.getMessage());
    }
}
