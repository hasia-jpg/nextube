package dev.nextube.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nextube.storage.DownloadLinks.Kind;
import dev.nextube.storage.DownloadLinks.Target;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class DownloadLinksTest {

    private static final byte[] SECRET = "a-test-secret-of-sufficient-length".getBytes(StandardCharsets.UTF_8);
    private static final String KEY = "0123456789abcdef0123456789abcdef";

    /** A clock the test can move. */
    private static final class TestClock extends Clock {
        Instant now = Instant.parse("2026-12-05T12:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final TestClock clock = new TestClock();
    private final DownloadLinks links = new DownloadLinks(SECRET, clock, Duration.ofMinutes(10));

    @Test
    void aSignedLinkVerifiesToTheSameTarget() {
        Target file = new Target(Kind.FILE, KEY, "abc123def456", "Playlist/001 - A [id].mp3");
        assertEquals(file, links.verify(links.sign(file)).orElseThrow());
        Target zip = new Target(Kind.ZIP, KEY, "abc123def456", "");
        assertEquals(zip, links.verify(links.sign(zip)).orElseThrow());
    }

    @Test
    void awkwardPathsSurviveTheRoundTrip() {
        for (String path : new String[] {"a b/c|d.mp3", "日本語/タイトル 🐍.mp3", "100% [x] (y) & z.mp4",
                "line\nbreak.mp3", "dot.in.name.mp3", "a=b+c/d.mp3"}) {
            Target t = new Target(Kind.FILE, KEY, "job1", path);
            assertEquals(t, links.verify(links.sign(t)).orElseThrow(), path);
        }
    }

    @Test
    void theTokenIsUrlSafeAndDoesNotRevealTheSession() {
        String token = links.sign(new Target(Kind.FILE, KEY, "job1", "a/b c.mp3"));
        assertTrue(token.matches("^[A-Za-z0-9_.-]+$"), token);
        assertTrue(token.length() < 1000);
    }

    @Test
    void aLinkExpiresAfterItsLifetime() {
        String token = links.sign(new Target(Kind.FILE, KEY, "job1", "a.mp3"));
        clock.now = clock.now.plusSeconds(600);                      // exactly at the end: still valid
        assertTrue(links.verify(token).isPresent());
        clock.now = clock.now.plusSeconds(1);
        assertTrue(links.verify(token).isEmpty());
        DownloadLinks.Verification v = links.verifyDetailed(token);
        assertTrue(v.expired());
        assertTrue(v.target().isEmpty());
    }

    @Test
    void aTamperedOrForgedTokenIsRejected() {
        Target t = new Target(Kind.FILE, KEY, "job1", "a.mp3");
        String token = links.sign(t);
        int dot = token.lastIndexOf('.');

        // change the payload but keep the old signature
        Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
        String forgedPayload = enc.encodeToString(("f\n" + KEY + "\njob1\n99999999999\nsecret.mp3")
                .getBytes(StandardCharsets.UTF_8));
        assertTrue(links.verify(forgedPayload + token.substring(dot)).isEmpty());

        // flip one character in the payload, and one in the signature
        char c = token.charAt(2) == 'A' ? 'B' : 'A';
        assertTrue(links.verify(token.substring(0, 2) + c + token.substring(3)).isEmpty());
        char d = token.charAt(dot + 2) == 'A' ? 'B' : 'A';
        assertTrue(links.verify(token.substring(0, dot + 2) + d + token.substring(dot + 3)).isEmpty());

        // another job's signature on this payload
        String other = links.sign(new Target(Kind.FILE, KEY, "job2", "a.mp3"));
        assertTrue(links.verify(token.substring(0, dot) + other.substring(other.lastIndexOf('.'))).isEmpty());

        // a link signed with a different secret
        DownloadLinks stranger = new DownloadLinks("another-secret-of-enough-length".getBytes(StandardCharsets.UTF_8),
                clock, Duration.ofMinutes(10));
        assertTrue(links.verify(stranger.sign(t)).isEmpty());
    }

    @Test
    void garbageNeverThrows() {
        for (String junk : new String[] {null, "", ".", "..", "abc", "abc.", ".abc", "!!!.???", "a.b.c",
                "x".repeat(5000), Base64.getUrlEncoder().withoutPadding().encodeToString("f\nonly\nthree".getBytes(StandardCharsets.UTF_8)) + ".AAAA"}) {
            assertTrue(links.verify(junk).isEmpty(), String.valueOf(junk).substring(0, Math.min(20, String.valueOf(junk).length())));
        }
    }

    @Test
    void theSecretMustBeLongEnough() {
        assertThrows(IllegalArgumentException.class,
                () -> new DownloadLinks(new byte[8], clock, Duration.ofMinutes(10)));
        assertThrows(IllegalArgumentException.class, () -> DownloadLinks.secretFrom("short"));
        assertArrayEquals("exactly-sixteen-ch".getBytes(StandardCharsets.UTF_8),
                DownloadLinks.secretFrom("exactly-sixteen-ch"));
    }

    @Test
    void withoutAConfiguredSecretARandomOneIsMade() {
        byte[] a = DownloadLinks.secretFrom("");
        byte[] b = DownloadLinks.secretFrom(null);
        assertEquals(32, a.length);
        assertNotEquals(java.util.Arrays.toString(a), java.util.Arrays.toString(b));
        assertFalse(java.util.Arrays.equals(a, new byte[32]));
    }
}
