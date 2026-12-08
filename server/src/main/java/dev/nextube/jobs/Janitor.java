package dev.nextube.jobs;

import dev.nextube.storage.JobStorage;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps the server from filling up. Open access means nobody tidies after themselves, so on a timer this:
 * <ol>
 *   <li>deletes finished jobs, and their files, once they are older than the retention time;</li>
 *   <li>deletes job folders that no job points at (left over from before a restart, which empties the
 *       in-memory job list), once they are older than a grace period;</li>
 *   <li>if the disk area is still over its cap, deletes the oldest finished jobs until it is not.</li>
 * </ol>
 * Jobs that are queued, running or paused are never touched.
 */
public final class Janitor implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(Janitor.class);

    /**
     * @param retention     how long a finished job and its files are kept
     * @param sweepEvery    time between runs
     * @param orphanGrace   how old a folder without a job must be before it is deleted
     * @param maxTotalBytes cap on all stored files; 0 or less means no cap
     */
    public record Settings(Duration retention, Duration sweepEvery, Duration orphanGrace, long maxTotalBytes) {
    }

    /** What one run removed. */
    public record Summary(int expiredJobs, int orphanFolders, int evictedForSpace) {
        public boolean isEmpty() {
            return expiredJobs == 0 && orphanFolders == 0 && evictedForSpace == 0;
        }
    }

    private final JobManager jobs;
    private final JobStorage storage;
    private final Settings settings;
    private final Clock clock;
    private ScheduledExecutorService scheduler;

    public Janitor(JobManager jobs, JobStorage storage, Settings settings, Clock clock) {
        this.jobs = jobs;
        this.storage = storage;
        this.settings = settings;
        this.clock = clock;
    }

    /** Starts the timer. The first run comes a minute after start-up, to tidy what a restart left behind. */
    public synchronized void start() {
        if (scheduler != null) {
            return;
        }
        scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "nextube-janitor");
            thread.setDaemon(true);
            return thread;
        });
        scheduler.scheduleWithFixedDelay(this::runSafely, 1, settings.sweepEvery().toMinutes(),
                TimeUnit.MINUTES);
    }

    @Override
    public synchronized void close() {
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
    }

    private void runSafely() {
        try {
            Summary summary = runOnce();
            if (!summary.isEmpty()) {
                log.info("Clean-up removed {} expired jobs, {} orphaned folders, {} jobs for space",
                        summary.expiredJobs(), summary.orphanFolders(), summary.evictedForSpace());
            }
        } catch (RuntimeException e) {
            log.error("Clean-up failed; it will try again", e);
        }
    }

    /** One clean-up pass. Public so tests (and an admin tool, later) can run it directly. */
    public Summary runOnce() {
        Instant now = clock.instant();

        int expired = 0;
        for (JobManager.JobRef ref : jobs.removeFinishedBefore(now.minus(settings.retention()))) {
            storage.deleteJob(JobStorage.keyOf(ref.owner()), ref.id());
            expired++;
        }

        Set<String> known = new HashSet<>();
        for (JobManager.JobRef ref : jobs.allJobs()) {
            known.add(JobStorage.keyOf(ref.owner()) + "/" + ref.id());
        }
        Instant orphanCutoff = now.minus(settings.orphanGrace());
        int orphans = 0;
        for (JobStorage.JobDirectory dir : storage.listJobDirs()) {
            if (!known.contains(dir.ownerKey() + "/" + dir.jobId())
                    && dir.lastModified().isBefore(orphanCutoff)) {
                storage.deleteJob(dir.ownerKey(), dir.jobId());
                orphans++;
            }
        }

        int evicted = 0;
        if (settings.maxTotalBytes() > 0) {
            while (storage.totalBytes() > settings.maxTotalBytes()) {
                var oldest = jobs.removeOldestFinished();
                if (oldest.isEmpty()) {
                    break; // only unfinished jobs are left; they are never evicted
                }
                storage.deleteJob(JobStorage.keyOf(oldest.get().owner()), oldest.get().id());
                evicted++;
            }
        }
        return new Summary(expired, orphans, evicted);
    }
}
