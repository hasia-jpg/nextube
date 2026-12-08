package dev.nextube.storage;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Short-lived signed download links. A browser follows a link with a plain {@code <a href>}, which cannot
 * carry the session header, and the session id must not go into a URL; so the server hands out a link
 * that is itself the permission to fetch one file (or a job's ZIP) for a few minutes.
 *
 * <p>A link is {@code base64url(payload) "." base64url(HMAC-SHA256)}. The payload holds the kind, the
 * hashed owner key (never the session id), the job id, the expiry and the path. Anyone who holds the link
 * can use it until it expires, like a pre-signed storage URL; it cannot be altered or extended.
 */
public final class DownloadLinks {

    public enum Kind {
        FILE("f"), ZIP("z");

        private final String code;

        Kind(String code) {
            this.code = code;
        }

        static Optional<Kind> fromCode(String code) {
            for (Kind kind : values()) {
                if (kind.code.equals(code)) {
                    return Optional.of(kind);
                }
            }
            return Optional.empty();
        }
    }

    /** What a valid link allows. {@code path} is empty for a ZIP. */
    public record Target(Kind kind, String ownerKey, String jobId, String path) {
    }

    private static final String HMAC = "HmacSHA256";

    private final byte[] secret;
    private final Clock clock;
    private final Duration lifetime;

    public DownloadLinks(byte[] secret, Clock clock, Duration lifetime) {
        if (secret.length < 16) {
            throw new IllegalArgumentException("The signing secret must be at least 16 bytes");
        }
        this.secret = secret.clone();
        this.clock = clock;
        this.lifetime = lifetime;
    }

    /**
     * The signing secret: the configured text, or 32 random bytes when none is configured (links then stop
     * working when the server restarts, which is harmless for ten-minute links).
     */
    public static byte[] secretFrom(String configured) {
        if (configured == null || configured.isBlank()) {
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            return random;
        }
        byte[] bytes = configured.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 16) {
            throw new IllegalArgumentException("nextube.download-secret must be at least 16 characters");
        }
        return bytes;
    }

    public String sign(Target target) {
        long expires = clock.instant().plus(lifetime).getEpochSecond();
        String payload = target.kind().code + "\n" + target.ownerKey() + "\n" + target.jobId() + "\n"
                + expires + "\n" + target.path();
        byte[] payloadBytes = payload.getBytes(StandardCharsets.UTF_8);
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        return encoder.encodeToString(payloadBytes) + "." + encoder.encodeToString(mac(payloadBytes));
    }

    /** The target when the link is genuine and has not expired; empty for anything else. */
    public Optional<Target> verify(String token) {
        return verifyDetailed(token).target();
    }

    /** Result of checking a link, so the caller can tell "expired" from "not valid". */
    public record Verification(Optional<Target> target, boolean expired) {
    }

    public Verification verifyDetailed(String token) {
        Verification invalid = new Verification(Optional.empty(), false);
        if (token == null || token.length() > 4096) {
            return invalid;
        }
        int dot = token.lastIndexOf('.');
        if (dot <= 0 || dot == token.length() - 1) {
            return invalid;
        }
        try {
            Base64.Decoder decoder = Base64.getUrlDecoder();
            byte[] payloadBytes = decoder.decode(token.substring(0, dot));
            byte[] signature = decoder.decode(token.substring(dot + 1));
            if (!MessageDigest.isEqual(mac(payloadBytes), signature)) {
                return invalid;
            }
            String[] parts = new String(payloadBytes, StandardCharsets.UTF_8).split("\n", 5);
            if (parts.length != 5) {
                return invalid;
            }
            Optional<Kind> kind = Kind.fromCode(parts[0]);
            if (kind.isEmpty()) {
                return invalid;
            }
            long expires = Long.parseLong(parts[3]);
            Target target = new Target(kind.get(), parts[1], parts[2], parts[4]);
            if (clock.instant().getEpochSecond() > expires) {
                return new Verification(Optional.empty(), true);
            }
            return new Verification(Optional.of(target), false);
        } catch (IllegalArgumentException e) {
            return invalid; // not base64, or not a number
        }
    }

    private byte[] mac(byte[] data) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(secret, HMAC));
            return mac.doFinal(data);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("HMAC-SHA256 is not available", e);
        }
    }
}
