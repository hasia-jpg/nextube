package dev.nextube.api;

import dev.nextube.core.RateLimiter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The optional shared access code that closes the site to people who do not have it. Empty means the
 * site is open. The code is compared in constant time, and an address that keeps sending wrong codes is
 * locked out for the rest of the minute, so the code cannot be guessed by brute force.
 *
 * <p>There are no accounts: this is one shared password, not an identity.
 */
@Component
public class AccessCode {

    /** How a presented code was judged. */
    public enum Outcome {
        /** No access code is configured; everybody is let in. */
        OPEN,
        /** The code is right. */
        GRANTED,
        /** Nothing was presented. */
        MISSING,
        /** A code was presented and it is wrong. */
        WRONG,
        /** This address sent too many wrong codes and is locked out for now. */
        THROTTLED
    }

    private final byte[] expectedDigest;
    private final RateLimiter wrongAttempts;

    public AccessCode(@Value("${nextube.access-code:}") String code,
                      @Value("${nextube.limits.access-failures-per-minute:10}") int wrongCodesPerMinute) {
        String trimmed = code == null ? "" : code.strip();
        this.expectedDigest = trimmed.isEmpty() ? null : sha256(trimmed);
        this.wrongAttempts = new RateLimiter(Math.max(1, wrongCodesPerMinute), Duration.ofMinutes(1));
    }

    /** True when a code is configured and every visitor must present it. */
    public boolean required() {
        return expectedDigest != null;
    }

    /**
     * Judges the code a request presented.
     *
     * @param presented the code from the request, or null
     * @param address   the visitor's address, used only to limit wrong guesses
     */
    public Outcome check(String presented, String address) {
        if (!required()) {
            return Outcome.OPEN;
        }
        if (presented == null || presented.isBlank()) {
            return Outcome.MISSING; // a first visit sends nothing; that is not a wrong guess
        }
        if (wrongAttempts.isExhausted(address)) {
            return Outcome.THROTTLED; // even the right code is refused while locked out
        }
        if (MessageDigest.isEqual(expectedDigest, sha256(presented.strip()))) {
            return Outcome.GRANTED;
        }
        wrongAttempts.tryAcquire(address);
        return Outcome.WRONG;
    }

    /** Hashing first makes the comparison take the same time whatever the lengths are. */
    private static byte[] sha256(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is part of every Java runtime", e);
        }
    }
}
