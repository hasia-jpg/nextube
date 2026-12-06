package dev.nextube.core;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The anonymous id a browser keeps for itself. There are no accounts: whoever presents the id owns the
 * jobs created with it, so the id must be unguessable. The frontend makes a random UUID; the server only
 * checks the shape, so a malformed value never reaches a map key, a log line or a file name.
 */
public final class SessionId {

    private static final Pattern SHAPE = Pattern.compile("^[A-Za-z0-9_-]{16,64}$");

    private SessionId() {
    }

    /** The id when the text has the right shape (16 to 64 letters, digits, {@code _} or {@code -}). */
    public static Optional<String> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String value = raw.strip();
        return SHAPE.matcher(value).matches() ? Optional.of(value) : Optional.empty();
    }

    /**
     * Picks the id from the request header, or from the query parameter when there is no header
     * (browsers cannot set headers on an EventSource).
     *
     * @throws NextubeException {@link ReasonCode#SESSION_REQUIRED} when neither holds a valid id
     */
    public static String require(String header, String queryParam) {
        return parse(header).or(() -> parse(queryParam))
                .orElseThrow(() -> new NextubeException(ReasonCode.SESSION_REQUIRED));
    }
}
