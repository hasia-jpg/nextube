package dev.nextube.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SessionIdTest {

    private static final String GOOD = "3f0c9a52-7b1e-4d1a-9c55-0e6a1f2b7c10";

    @Test
    void acceptsUuidsAndSimilarIds() {
        assertEquals(GOOD, SessionId.parse(GOOD).orElseThrow());
        assertEquals(GOOD, SessionId.parse("  " + GOOD + " ").orElseThrow());
        assertTrue(SessionId.parse("A".repeat(16)).isPresent());
        assertTrue(SessionId.parse("a_b-c".repeat(12)).isPresent()); // 60 characters
    }

    @Test
    void rejectsAnythingElse() {
        for (String bad : new String[] {null, "", "short", "A".repeat(15), "A".repeat(65),
                GOOD + "/../x", GOOD + " x", "id with spaces 12345678", "ünïcode-id-1234567890",
                "a;b'c\"d<>e-1234567890"}) {
            assertFalse(SessionId.parse(bad).isPresent(), String.valueOf(bad));
        }
    }

    @Test
    void theHeaderWinsAndTheQueryParameterIsTheFallback() {
        String other = "b".repeat(20);
        assertEquals(GOOD, SessionId.require(GOOD, other));
        assertEquals(other, SessionId.require(null, other));
        assertEquals(other, SessionId.require("bad", other)); // an invalid header does not block a valid parameter
    }

    @Test
    void missingOrInvalidIsRejectedWithItsOwnCode() {
        NextubeException e = assertThrows(NextubeException.class, () -> SessionId.require(null, null));
        assertEquals(ReasonCode.SESSION_REQUIRED, e.reason());
        assertThrows(NextubeException.class, () -> SessionId.require("bad", "worse"));
    }
}
