package dev.nextube.jobs;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nextube.core.DownloadOptions;
import dev.nextube.storage.JobStorage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class JanitorTest {

    private static final String OWNER = "owner-aaaaaaaaaaaaaaaa";
    private static final String OTHER = "owner-bbbbbbbbbbbbbbbb";
    private static final Duration WAIT = Duration.ofSeconds(10);
    private static final String URL = "https://www.youtube.com/watch?v=dQw4w9WgXcQ";

    private final TestClock clock = TestClock.atRealNow();
    private final JobStorage storage;
    private final JobManager manager;
    private final CountDownLatch gate = new CountDownLatch(1);

    JanitorTest() throws IOException {
        storage = new JobStorage(Files.createTempDirectory("nextube-janitor").resolve("sessions"));
        // A job writes as many bytes as its title says, then finishes; "blocked" waits at the gate.
        manager = new JobManager((job, attempt, ctx) -> {
            if (job.title().equals("blocked")) {
                gate.await(5, TimeUnit.SECONDS);
            } else {
                write(storage.filesDir(JobStorage.keyOf(job.owner()), job.jobId()).resolve("a.bin"),
                        Integer.parseInt(job.title()));
            }
        }, new JobManager.Limits(3, 500, 1000, 1000), clock, System::nanoTime, Duration.ZERO);
    }

    private static void write(Path file, int bytes) throws IOException {
        Files.createDirectories(file.getParent());
        Files.write(file, new byte[bytes]);
    }

    private Janitor janitor(Duration retention, Duration grace, long maxTotalBytes) {
        return new Janitor(manager, storage,
                new Janitor.Settings(retention, Duration.ofMinutes(10), grace, maxTotalBytes), clock);
    }

    private String run(String owner, String title) throws Exception {
        String id = manager.create(owner, new JobManager.NewJob(URL, title, "Video", DownloadOptions.defaults(),
                "Best quality · MP4", "")).id();
        manager.awaitIdle(WAIT);
        return id;
    }

    private Path jobDir(String owner, String id) {
        return storage.jobDir(JobStorage.keyOf(owner), id);
    }

    private static void age(Path root, Instant to) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path p : (Iterable<Path>) walk::iterator) {
                Files.setLastModifiedTime(p, FileTime.from(to));
            }
        }
    }

    @Test
    void finishedJobsAndTheirFilesAreRemovedAfterTheRetentionTime() throws Exception {
        String id = run(OWNER, "10");
        assertTrue(Files.exists(jobDir(OWNER, id)));

        clock.advance(Duration.ofHours(25));
        Janitor.Summary summary = janitor(Duration.ofHours(24), Duration.ofHours(1), 0).runOnce();

        assertEquals(new Janitor.Summary(1, 0, 0), summary);
        assertThrows(JobNotFoundException.class, () -> manager.get(OWNER, id));
        assertFalse(Files.exists(jobDir(OWNER, id)));
    }

    @Test
    void recentJobsStay() throws Exception {
        String id = run(OWNER, "10");
        clock.advance(Duration.ofHours(23));
        assertTrue(janitor(Duration.ofHours(24), Duration.ofHours(1), 0).runOnce().isEmpty());
        assertEquals("completed", manager.get(OWNER, id).state());
        assertTrue(Files.exists(jobDir(OWNER, id)));
    }

    @Test
    void theRetentionTimeCountsFromWhenTheJobFinished() throws Exception {
        clock.advance(Duration.ofHours(30));            // the job is created and finished 30 hours in
        String id = run(OWNER, "10");
        clock.advance(Duration.ofHours(1));
        assertTrue(janitor(Duration.ofHours(24), Duration.ofHours(1), 0).runOnce().isEmpty());
        assertEquals("completed", manager.get(OWNER, id).state());
    }

    @Test
    void jobsThatAreNotFinishedAreNeverRemoved() throws Exception {
        String id = manager.create(OWNER, new JobManager.NewJob(URL, "blocked", "Video",
                DownloadOptions.defaults(), "x", "")).id();
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (!manager.get(OWNER, id).state().equals("running") && System.nanoTime() < deadline) {
            Thread.sleep(5);
        }
        write(storage.filesDir(JobStorage.keyOf(OWNER), id).resolve("partial.bin"), 5000);

        clock.advance(Duration.ofDays(30));
        assertTrue(janitor(Duration.ofHours(24), Duration.ofHours(1), 100).runOnce().isEmpty());   // even over the cap
        assertEquals("running", manager.get(OWNER, id).state());
        assertTrue(Files.exists(jobDir(OWNER, id)));
        gate.countDown();
        manager.awaitIdle(WAIT);
    }

    @Test
    void foldersNoJobPointsAtAreRemovedOnceTheyAreOldEnough() throws Exception {
        String ghostOwner = "ghost-owner-aaaaaaaaaaaa";
        Path oldOrphan = jobDir(ghostOwner, "orphanold0001");
        Path youngOrphan = jobDir(ghostOwner, "orphanyoung01");
        write(oldOrphan.resolve("files/a.bin"), 10);
        write(youngOrphan.resolve("files/a.bin"), 10);
        age(oldOrphan, clock.now().minus(Duration.ofHours(3)));        // left over from before a restart

        String live = run(OWNER, "10");                                 // a real job: never an orphan
        age(jobDir(OWNER, live), clock.now().minus(Duration.ofHours(3)));

        Janitor.Summary summary = janitor(Duration.ofHours(24), Duration.ofHours(1), 0).runOnce();

        assertEquals(new Janitor.Summary(0, 1, 0), summary);
        assertFalse(Files.exists(oldOrphan));
        assertTrue(Files.exists(youngOrphan));                          // too recent: might still be written
        assertTrue(Files.exists(jobDir(OWNER, live)));
    }

    @Test
    void whenOverTheDiskCapTheOldestFinishedJobsGoFirst() throws Exception {
        String first = run(OWNER, "1000");
        clock.advance(Duration.ofMinutes(1));
        String second = run(OTHER, "1000");
        clock.advance(Duration.ofMinutes(1));
        String third = run(OWNER, "1000");
        assertEquals(3000, storage.totalBytes());

        Janitor.Summary summary = janitor(Duration.ofDays(30), Duration.ofHours(1), 1500).runOnce();

        assertEquals(new Janitor.Summary(0, 0, 2), summary);
        assertThrows(JobNotFoundException.class, () -> manager.get(OWNER, first));
        assertThrows(JobNotFoundException.class, () -> manager.get(OTHER, second));
        assertEquals("completed", manager.get(OWNER, third).state());     // the newest survives
        assertEquals(1000, storage.totalBytes());
    }

    @Test
    void aCapOfZeroMeansNoEviction() throws Exception {
        run(OWNER, "1000");
        run(OTHER, "1000");
        assertTrue(janitor(Duration.ofDays(30), Duration.ofHours(1), 0).runOnce().isEmpty());
        assertEquals(2000, storage.totalBytes());
    }

    @Test
    void startingTwiceAndClosingAreHarmless() {
        Janitor janitor = janitor(Duration.ofHours(24), Duration.ofHours(1), 0);
        assertDoesNotThrow(() -> {
            janitor.start();
            janitor.start();
            janitor.close();
            janitor.close();
        });
    }
}
