package dev.nextube.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class CookieStoreTest {

    private static final String SESSION = "3f0c9a52-7b1e-4d1a-9c55-0e6a1f2b7c10";
    private static final String OTHER = "a-different-session-id-123456";
    private static final String TEXT = "# Netscape HTTP Cookie File\n"
            + ".youtube.com\tTRUE\t/\tTRUE\t1893456000\tSID\tsecret-value\n"
            + "#HttpOnly_.youtube.com\tTRUE\t/\tTRUE\t1893456000\tLOGIN\tsecret-2\n";

    /** A clock that tests move forward. */
    private static final class MovableClock extends Clock {
        private Instant now = Instant.parse("2026-12-07T10:00:00Z");

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private static Path newRoot() throws IOException {
        return Files.createTempDirectory("nextube-cookies").resolve("cookies");
    }

    @Test
    void savesAndReportsStatusWithoutRevealingContent() throws IOException {
        MovableClock clock = new MovableClock();
        CookieStore store = new CookieStore(newRoot(), Duration.ofHours(24), clock);
        assertTrue(store.status(SESSION).isEmpty());

        CookieStore.Status saved = store.save(SESSION, TEXT, 2);
        assertEquals(clock.instant(), saved.savedAt());
        assertEquals(clock.instant().plus(Duration.ofHours(24)), saved.expiresAt());

        CookieStore.Status status = store.status(SESSION).orElseThrow();
        assertEquals(2, status.count());
        assertEquals(saved.expiresAt(), status.expiresAt());
    }

    @Test
    void fileNameIsAHashNeverTheSessionId() throws IOException {
        Path root = newRoot();
        CookieStore store = new CookieStore(root, Duration.ofHours(24), new MovableClock());
        store.save(SESSION, TEXT, 2);
        try (Stream<Path> files = Files.list(root)) {
            String name = files.findFirst().orElseThrow().getFileName().toString();
            assertFalse(name.contains(SESSION));
            assertEquals(JobStorage.keyOf(SESSION) + ".txt", name);
        }
    }

    @Test
    void oneSessionCannotSeeAnothers() throws IOException {
        CookieStore store = new CookieStore(newRoot(), Duration.ofHours(24), new MovableClock());
        store.save(SESSION, TEXT, 2);
        assertTrue(store.status(OTHER).isEmpty());
        assertFalse(store.copyTo(OTHER, Files.createTempDirectory("x").resolve("cookies.txt")));
    }

    @Test
    void savingAgainReplacesTheFile() throws IOException {
        CookieStore store = new CookieStore(newRoot(), Duration.ofHours(24), new MovableClock());
        store.save(SESSION, TEXT, 2);
        store.save(SESSION, "# Netscape HTTP Cookie File\n.youtube.com\tTRUE\t/\tTRUE\t1\ta\tb\n", 1);
        assertEquals(1, store.status(SESSION).orElseThrow().count());
    }

    @Test
    void deleteRemovesTheFile() throws IOException {
        CookieStore store = new CookieStore(newRoot(), Duration.ofHours(24), new MovableClock());
        store.save(SESSION, TEXT, 2);
        assertTrue(store.delete(SESSION));
        assertTrue(store.status(SESSION).isEmpty());
        assertFalse(store.delete(SESSION));
    }

    @Test
    void expiresAfterTheTimeToLive() throws IOException {
        MovableClock clock = new MovableClock();
        Path root = newRoot();
        CookieStore store = new CookieStore(root, Duration.ofHours(24), clock);
        store.save(SESSION, TEXT, 2);
        clock.advance(Duration.ofHours(23));
        assertTrue(store.status(SESSION).isPresent());
        clock.advance(Duration.ofHours(1));
        assertTrue(store.status(SESSION).isEmpty());
        assertFalse(Files.exists(root.resolve(JobStorage.keyOf(SESSION) + ".txt")), "expired file is deleted");
    }

    @Test
    void anExpiredFileIsNotCopiedToAJob() throws IOException {
        MovableClock clock = new MovableClock();
        CookieStore store = new CookieStore(newRoot(), Duration.ofHours(1), clock);
        store.save(SESSION, TEXT, 2);
        clock.advance(Duration.ofHours(2));
        assertFalse(store.copyTo(SESSION, Files.createTempDirectory("job").resolve("cookies.txt")));
    }

    @Test
    void copyGivesTheJobItsOwnFile() throws IOException {
        CookieStore store = new CookieStore(newRoot(), Duration.ofHours(24), new MovableClock());
        store.save(SESSION, TEXT, 2);
        Path target = Files.createTempDirectory("job").resolve("nested").resolve("cookies.txt");
        assertTrue(store.copyTo(SESSION, target));
        assertEquals(TEXT, Files.readString(target));

        Files.writeString(target, "yt-dlp rewrote this"); // what yt-dlp does on exit
        Path again = target.resolveSibling("again.txt");
        assertTrue(store.copyTo(SESSION, again));
        assertEquals(TEXT, Files.readString(again), "the stored original is unchanged by a job");
    }

    @Test
    void sweepRemovesOnlyExpiredFilesAndStrayTemps() throws IOException {
        MovableClock clock = new MovableClock();
        Path root = newRoot();
        CookieStore store = new CookieStore(root, Duration.ofHours(24), clock);
        store.save(SESSION, TEXT, 2);
        clock.advance(Duration.ofHours(10));
        store.save(OTHER, TEXT, 2);
        Path stray = Files.createFile(root.resolve("upload-1.tmp"));
        Files.setLastModifiedTime(stray, FileTime.from(clock.instant().minus(Duration.ofHours(1))));

        assertEquals(1, store.sweep(), "only the stray temp file is old enough so far");
        clock.advance(Duration.ofHours(15)); // the first file is now 25 hours old, the second 15
        assertEquals(1, store.sweep());
        assertTrue(store.status(OTHER).isPresent());
        assertTrue(store.status(SESSION).isEmpty());
        assertEquals(0, new CookieStore(root.resolveSibling("missing"), Duration.ofHours(1), clock).sweep());
    }
}
