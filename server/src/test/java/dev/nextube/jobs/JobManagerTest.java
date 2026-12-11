package dev.nextube.jobs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nextube.core.DownloadOptions;
import dev.nextube.core.JobInterruptedException;
import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import dev.nextube.jobs.JobEvent.LogEvent;
import dev.nextube.jobs.JobEvent.ProgressEvent;
import dev.nextube.jobs.JobEvent.StateEvent;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;

/** Ported from reference/python-server/tests/test_jobs.py, with real threads instead of an event loop. */
class JobManagerTest {

    private static final String URL = "https://www.youtube.com/watch?v=dQw4w9WgXcQ";
    private static final Duration WAIT = Duration.ofSeconds(10);
    private static final String OWNER = "owner-aaaaaaaaaaaaaaaa";
    private static final String OTHER = "owner-bbbbbbbbbbbbbbbb";

    private static JobManager.NewJob job(String title) {
        return new JobManager.NewJob(URL, title, "Video", DownloadOptions.defaults(), "Best quality · MP4", "");
    }

    private static JobManager manager(JobRunner runner, int maxConcurrent, int maxLogLines) {
        // generous per-owner and total caps, so these tests are about other things
        return manager(runner, new JobManager.Limits(maxConcurrent, maxLogLines, 1000, 1000));
    }

    private static JobManager manager(JobRunner runner, JobManager.Limits limits) {
        return new JobManager(runner, limits, Clock.systemUTC(), System::nanoTime, Duration.ZERO);
    }

    private static JobManager manager(JobRunner runner, Clock clock) {
        return new JobManager(runner, new JobManager.Limits(2, 500, 1000, 1000), clock, System::nanoTime,
                Duration.ZERO);
    }

    private static void waitFor(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("condition not reached in time");
            }
            Thread.sleep(5);
        }
    }

    private static void waitForState(JobManager m, String id, String state) throws InterruptedException {
        waitFor(() -> m.get(OWNER, id).state().equals(state));
    }

    private static List<JobEvent> drain(Subscription s) {
        List<JobEvent> events = new ArrayList<>();
        s.events().drainTo(events);
        return events;
    }

    @Test
    void aTranscriptSpecReachesTheRunnerAndADownloadJobHasNone() throws Exception {
        List<dev.nextube.transcripts.TranscriptRunner.TranscriptJob> seen =
                Collections.synchronizedList(new ArrayList<>());
        try (JobManager m = manager((work, attempt, ctx) -> seen.add(work.transcript()), 2, 100)) {
            dev.nextube.transcripts.TranscriptRunner.TranscriptJob spec =
                    new dev.nextube.transcripts.TranscriptRunner.TranscriptJob("Course",
                            List.of(new dev.nextube.transcripts.TranscriptRunner.Video("dQw4w9WgXcQ", "Song")),
                            dev.nextube.transcripts.TranscriptOptions.defaults());
            String withSpec = m.create(OWNER, new JobManager.NewJob(URL, "t", "Video", DownloadOptions.defaults(),
                    "Transcript · MD", "", spec)).id();
            String plain = m.create(OWNER, job("plain")).id();
            waitForState(m, withSpec, "completed");
            waitForState(m, plain, "completed");
        }
        assertEquals(2, seen.size());
        assertTrue(seen.stream().anyMatch(s -> s != null && s.heading().equals("Course")));
        assertTrue(seen.stream().anyMatch(s -> s == null));
    }

    @Test
    void completesAndPublishesEvents() throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        try (JobManager m = manager((j, attempt, ctx) -> {
            go.await();
            ctx.log("start");
            ctx.progress(50, "1.0 MiB/s", "00:05");
            ctx.progress(100, "--", "--");
        }, 2, 500)) {
            JobView created = m.create(OWNER, job("T"));
            assertTrue(created.state().equals("queued") || created.state().equals("running"));
            waitForState(m, created.id(), "running");
            Subscription sub = m.subscribe(OWNER, created.id());
            assertEquals("running", sub.snapshot().state());
            go.countDown();
            m.awaitIdle(WAIT);

            JobView done = m.get(OWNER, created.id());
            assertEquals("completed", done.state());
            assertEquals(100.0, done.progress());
            assertTrue(done.logs().contains("start"));
            assertEquals("[done] Finished", done.logs().get(done.logs().size() - 1));
            assertTrue(done.finishedAt() != null);

            List<JobEvent> events = drain(sub);
            assertTrue(events.stream().allMatch(e -> e.jobId().equals(created.id())));
            assertTrue(events.stream().anyMatch(e -> e instanceof LogEvent l && l.line().equals("start")));
            assertTrue(events.stream().anyMatch(e -> e instanceof ProgressEvent p && p.progress() == 50.0
                    && p.speed().equals("1.0 MiB/s")));
            List<String> states = events.stream().filter(e -> e instanceof StateEvent)
                    .map(e -> ((StateEvent) e).state()).toList();
            assertEquals(List.of("completed"), states);
            sub.close();
        }
    }

    @Test
    void failureIsClassifiedAndRetryWorks() throws Exception {
        List<Integer> attempts = Collections.synchronizedList(new ArrayList<>());
        try (JobManager m = manager((j, attempt, ctx) -> {
            attempts.add(attempt);
            if (attempt == 1) {
                throw new RuntimeException("ERROR: HTTP Error 403: Forbidden");
            }
        }, 2, 500)) {
            JobView created = m.create(OWNER, job("T"));
            m.awaitIdle(WAIT);
            JobView failed = m.get(OWNER, created.id());
            assertEquals("failed", failed.state());
            assertTrue(failed.failureReason().contains("403"));
            assertFalse(failed.failureFix().isBlank());
            assertTrue(failed.logs().stream().anyMatch(l -> l.startsWith("[error] ERROR: HTTP Error 403")));
            assertTrue(failed.finishedAt() != null);

            m.retry(OWNER, created.id());
            assertNull(m.get(OWNER, created.id()).failureReason());
            m.awaitIdle(WAIT);
            assertEquals("completed", m.get(OWNER, created.id()).state());
            assertEquals(List.of(1, 2), attempts);
        }
    }

    @Test
    void pauseAndResumeARunningJob() throws Exception {
        try (JobManager m = manager((j, attempt, ctx) -> {
            if (attempt == 1) {
                while (!ctx.shouldStop()) {
                    Thread.sleep(5);
                }
                throw new JobInterruptedException();
            }
        }, 2, 500)) {
            String id = m.create(OWNER, job("T")).id();
            waitForState(m, id, "running");
            m.pause(OWNER, id);
            m.awaitIdle(WAIT);
            assertEquals("paused", m.get(OWNER, id).state());
            assertTrue(m.get(OWNER, id).logs().contains("[nextube] Pause requested"));
            m.resume(OWNER, id);
            m.awaitIdle(WAIT);
            assertEquals("completed", m.get(OWNER, id).state());
        }
    }

    @Test
    void cancelARunningJobThenRetryAndCancelAgain() throws Exception {
        try (JobManager m = manager((j, attempt, ctx) -> {
            while (!ctx.shouldStop()) {
                Thread.sleep(5);
            }
            throw new JobInterruptedException();
        }, 2, 500)) {
            String id = m.create(OWNER, job("T")).id();
            waitForState(m, id, "running");
            m.cancel(OWNER, id);
            m.awaitIdle(WAIT);
            assertEquals("cancelled", m.get(OWNER, id).state());
            assertTrue(m.get(OWNER, id).finishedAt() != null);

            JobView retried = m.retry(OWNER, id);   // cancelled jobs can be retried
            assertEquals("queued", retried.state());
            assertEquals(0.0, retried.progress());
            assertNull(retried.finishedAt());
            m.cancel(OWNER, id);                    // works whether the retry is still queued or already running
            m.awaitIdle(WAIT);
            assertEquals("cancelled", m.get(OWNER, id).state());
        }
    }

    @Test
    void pauseAQueuedJobThenResume() throws Exception {
        CountDownLatch gate = new CountDownLatch(1);
        AtomicInteger runsOfB = new AtomicInteger();
        try (JobManager m = manager((j, attempt, ctx) -> {
            if (j.title().equals("A")) {
                gate.await(5, TimeUnit.SECONDS);
            } else {
                runsOfB.incrementAndGet();
            }
        }, 1, 500)) {
            String a = m.create(OWNER, job("A")).id();
            String b = m.create(OWNER, job("B")).id();
            waitForState(m, a, "running");
            assertEquals("queued", m.get(OWNER, b).state());
            assertEquals("paused", m.pause(OWNER, b).state());
            gate.countDown();
            m.awaitIdle(WAIT);
            assertEquals("completed", m.get(OWNER, a).state());
            assertEquals("paused", m.get(OWNER, b).state());
            assertEquals(0, runsOfB.get());
            m.resume(OWNER, b);
            m.awaitIdle(WAIT);
            assertEquals("completed", m.get(OWNER, b).state());
            assertEquals(1, runsOfB.get()); // the superseded run never executed
        }
    }

    @Test
    void cancelAQueuedJobNeverRunsIt() throws Exception {
        CountDownLatch gate = new CountDownLatch(1);
        AtomicInteger runsOfB = new AtomicInteger();
        try (JobManager m = manager((j, attempt, ctx) -> {
            if (j.title().equals("A")) {
                gate.await(5, TimeUnit.SECONDS);
            } else {
                runsOfB.incrementAndGet();
            }
        }, 1, 500)) {
            String a = m.create(OWNER, job("A")).id();
            String b = m.create(OWNER, job("B")).id();
            waitForState(m, a, "running");
            assertEquals("cancelled", m.cancel(OWNER, b).state());
            gate.countDown();
            m.awaitIdle(WAIT);
            assertEquals("cancelled", m.get(OWNER, b).state());
            assertEquals(0, runsOfB.get());
        }
    }

    @Test
    void neverRunsMoreJobsThanTheLimit() throws Exception {
        AtomicInteger running = new AtomicInteger();
        AtomicInteger peak = new AtomicInteger();
        try (JobManager m = manager((j, attempt, ctx) -> {
            int now = running.incrementAndGet();
            peak.accumulateAndGet(now, Math::max);
            Thread.sleep(60);
            running.decrementAndGet();
        }, 2, 500)) {
            for (int i = 0; i < 5; i++) {
                m.create(OWNER, job("T" + i));
            }
            m.awaitIdle(WAIT);
            assertEquals(2, peak.get());
            assertEquals(5, m.list(OWNER).size());
            assertTrue(m.list(OWNER).stream().allMatch(v -> v.state().equals("completed")));
        }
    }

    @Test
    void invalidTransitionsAndMissingJobs() throws Exception {
        try (JobManager m = manager((j, attempt, ctx) -> { }, 2, 500)) {
            String id = m.create(OWNER, job("T")).id();
            m.awaitIdle(WAIT);
            assertThrows(InvalidTransitionException.class, () -> m.pause(OWNER, id));
            assertThrows(InvalidTransitionException.class, () -> m.resume(OWNER, id));
            assertThrows(InvalidTransitionException.class, () -> m.cancel(OWNER, id));
            assertThrows(InvalidTransitionException.class, () -> m.retry(OWNER, id));
            assertEquals("Cannot pause a completed job",
                    assertThrows(InvalidTransitionException.class, () -> m.pause(OWNER, id)).getMessage());
            assertThrows(JobNotFoundException.class, () -> m.get(OWNER, "nope"));
            assertThrows(JobNotFoundException.class, () -> m.subscribe(OWNER, "nope"));
        }
    }

    @Test
    void logsAreCapped() throws Exception {
        try (JobManager m = manager((j, attempt, ctx) -> {
            for (int i = 0; i < 50; i++) {
                ctx.log("line " + i);
            }
        }, 2, 10)) {
            String id = m.create(OWNER, job("T")).id();
            m.awaitIdle(WAIT);
            List<String> logs = m.get(OWNER, id).logs();
            assertEquals(10, logs.size());
            assertEquals("[done] Finished", logs.get(logs.size() - 1));
        }
    }

    @Test
    void listIsNewestFirst() throws Exception {
        try (JobManager m = manager((j, attempt, ctx) -> { }, 2, 500)) {
            String first = m.create(OWNER, job("first")).id();
            String second = m.create(OWNER, job("second")).id();
            m.awaitIdle(WAIT);
            assertEquals(List.of(second, first), m.list(OWNER).stream().map(JobView::id).toList());
        }
    }

    @Test
    void progressReportsAreThrottledButOneHundredAlwaysGetsThrough() throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        long[] clock = {1_000_000_000L};
        try (JobManager m = new JobManager((j, attempt, ctx) -> {
            go.await();
            ctx.progress(10, "a", "b");
            ctx.progress(20, "a", "b");   // same instant: dropped
            clock[0] += 600_000_000L;
            ctx.progress(30, "a", "b");   // 600 ms later: kept
            ctx.progress(40, "a", "b");   // same instant: dropped
            ctx.progress(100, "a", "b");  // always kept
        }, new JobManager.Limits(2, 500, 1000, 1000), Clock.systemUTC(), () -> clock[0],
                Duration.ofMillis(500))) {
            String id = m.create(OWNER, job("T")).id();
            waitForState(m, id, "running");
            Subscription sub = m.subscribe(OWNER, id);
            go.countDown();
            m.awaitIdle(WAIT);
            List<Double> percents = drain(sub).stream().filter(e -> e instanceof ProgressEvent)
                    .map(e -> ((ProgressEvent) e).progress()).toList();
            assertEquals(List.of(10.0, 30.0, 100.0), percents);
        }
    }

    @Test
    void progressIsClamped() throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        try (JobManager m = manager((j, attempt, ctx) -> {
            go.await();
            ctx.progress(-5, "--", "--");
            ctx.progress(250, "--", "--");
        }, 2, 500)) {
            String id = m.create(OWNER, job("T")).id();
            waitForState(m, id, "running");
            Subscription sub = m.subscribe(OWNER, id);
            go.countDown();
            m.awaitIdle(WAIT);
            List<Double> percents = drain(sub).stream().filter(e -> e instanceof ProgressEvent)
                    .map(e -> ((ProgressEvent) e).progress()).toList();
            assertEquals(List.of(0.0, 100.0), percents);
        }
    }

    @Test
    void theRunnerSeesNoTitleWhenTheTitleIsJustTheLink() throws Exception {
        List<String> seen = Collections.synchronizedList(new ArrayList<>());
        try (JobManager m = manager((j, attempt, ctx) -> seen.add(String.valueOf(j.title())), 2, 500)) {
            m.create(OWNER, job(URL));
            m.create(OWNER, job("Python for beginners"));
            m.awaitIdle(WAIT);
            assertTrue(seen.contains("null"));
            assertTrue(seen.contains("Python for beginners"));
        }
    }

    @Test
    void subscriptionSnapshotIsTakenTogetherWithRegistration() throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        try (JobManager m = manager((j, attempt, ctx) -> go.await(), 2, 500)) {
            String id = m.create(OWNER, job("T")).id();
            waitForState(m, id, "running");
            Subscription sub = m.subscribe(OWNER, id);
            assertEquals("running", sub.snapshot().state());
            assertTrue(sub.events().isEmpty());
            go.countDown();
            m.awaitIdle(WAIT);
            assertTrue(drain(sub).stream().anyMatch(e -> e instanceof StateEvent s && s.state().equals("completed")));
            sub.close();
            sub.close(); // closing twice is harmless
        }
    }

    @Test
    void aFullQueueDropsOldestEventsInsteadOfBlocking() throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        try (JobManager m = manager((j, attempt, ctx) -> {
            go.await();
            for (int i = 0; i < EventBus.QUEUE_CAPACITY + 50; i++) {
                ctx.log("line " + i);
            }
        }, 2, 5)) {
            String id = m.create(OWNER, job("T")).id();
            waitForState(m, id, "running");
            Subscription sub = m.subscribe(OWNER, id);
            go.countDown();
            m.awaitIdle(WAIT);
            List<JobEvent> events = drain(sub);
            assertEquals(EventBus.QUEUE_CAPACITY, events.size());
            JobEvent last = events.get(events.size() - 1);
            assertTrue(last instanceof StateEvent s && s.state().equals("completed"));
        }
    }

    @Test
    void jobsBelongToTheirOwner() throws Exception {
        try (JobManager m = manager((j, attempt, ctx) -> { }, 2, 500)) {
            String id = m.create(OWNER, job("mine")).id();
            m.awaitIdle(WAIT);

            assertEquals("completed", m.get(OWNER, id).state());
            assertEquals(1, m.list(OWNER).size());

            // someone else sees nothing, and cannot tell the job exists
            assertTrue(m.list(OTHER).isEmpty());
            assertThrows(JobNotFoundException.class, () -> m.get(OTHER, id));
            assertThrows(JobNotFoundException.class, () -> m.subscribe(OTHER, id));
            assertThrows(JobNotFoundException.class, () -> m.pause(OTHER, id));
            assertThrows(JobNotFoundException.class, () -> m.resume(OTHER, id));
            assertThrows(JobNotFoundException.class, () -> m.cancel(OTHER, id));
            assertThrows(JobNotFoundException.class, () -> m.retry(OTHER, id));
            assertEquals("completed", m.get(OWNER, id).state());
        }
    }

    @Test
    void anOwnerCanOnlyHaveSoManyUnfinishedJobs() throws Exception {
        CountDownLatch gate = new CountDownLatch(1);
        // jobs wait at the gate but still obey a cancel request, like the real runner
        try (JobManager m = manager((j, attempt, ctx) -> {
            while (gate.getCount() > 0) {
                if (ctx.shouldStop()) {
                    throw new JobInterruptedException();
                }
                Thread.sleep(5);
            }
        }, new JobManager.Limits(5, 500, 2, 100))) {
            String first = m.create(OWNER, job("1")).id();
            m.create(OWNER, job("2"));
            NextubeException e = assertThrows(NextubeException.class, () -> m.create(OWNER, job("3")));
            assertEquals(ReasonCode.LIMIT_REACHED, e.reason());
            assertTrue(e.getMessage().contains("2 downloads in progress"));

            m.create(OTHER, job("someone else is not affected"));

            m.cancel(OWNER, first);                         // finishing one makes room again
            waitForState(m, first, "cancelled");
            m.create(OWNER, job("3"));
            gate.countDown();
            m.awaitIdle(WAIT);
        }
    }

    @Test
    void retryingCountsAsUnfinishedAgain() throws Exception {
        CountDownLatch gate = new CountDownLatch(1);
        try (JobManager m = manager((j, attempt, ctx) -> {
            if (j.title().equals("fails")) {
                throw new RuntimeException("boom");
            }
            gate.await(5, TimeUnit.SECONDS);
        }, new JobManager.Limits(5, 500, 1, 100))) {
            String failed = m.create(OWNER, job("fails")).id();
            waitForState(m, failed, "failed");
            m.create(OWNER, job("blocks"));                  // the only unfinished slot
            NextubeException e = assertThrows(NextubeException.class, () -> m.retry(OWNER, failed));
            assertEquals(ReasonCode.LIMIT_REACHED, e.reason());
            assertEquals("failed", m.get(OWNER, failed).state());   // nothing was changed
            gate.countDown();
            m.awaitIdle(WAIT);
        }
    }

    @Test
    void theWholeServerHasALimitToo() throws Exception {
        CountDownLatch gate = new CountDownLatch(1);
        try (JobManager m = manager((j, attempt, ctx) -> gate.await(5, TimeUnit.SECONDS),
                new JobManager.Limits(5, 500, 5, 2))) {
            m.create(OWNER, job("1"));
            m.create(OTHER, job("2"));
            NextubeException e = assertThrows(NextubeException.class,
                    () -> m.create("owner-cccccccccccccccc", job("3")));
            assertEquals(ReasonCode.LIMIT_REACHED, e.reason());
            assertTrue(e.getMessage().contains("busy"));
            gate.countDown();
            m.awaitIdle(WAIT);
        }
    }

    @Test
    void finishedJobsDoNotCountTowardTheLimits() throws Exception {
        try (JobManager m = manager((j, attempt, ctx) -> { }, new JobManager.Limits(2, 500, 1, 1))) {
            for (int i = 0; i < 5; i++) {
                String id = m.create(OWNER, job("T" + i)).id();
                m.awaitIdle(WAIT);
                assertEquals("completed", m.get(OWNER, id).state());
            }
            assertEquals(5, m.list(OWNER).size());
        }
    }

    @Test
    void aFinishedJobCanBeDeletedAndIsThenGone() throws Exception {
        try (JobManager m = manager((j, attempt, ctx) -> { }, 2, 500)) {
            String id = m.create(OWNER, job("T")).id();
            m.awaitIdle(WAIT);
            JobManager.JobRef ref = m.delete(OWNER, id);
            assertEquals(new JobManager.JobRef(OWNER, id), ref);
            assertThrows(JobNotFoundException.class, () -> m.get(OWNER, id));
            assertTrue(m.list(OWNER).isEmpty());
            assertThrows(JobNotFoundException.class, () -> m.delete(OWNER, id));   // already gone
        }
    }

    @Test
    void anUnfinishedJobCannotBeDeleted() throws Exception {
        CountDownLatch gate = new CountDownLatch(1);
        try (JobManager m = manager((j, attempt, ctx) -> gate.await(5, TimeUnit.SECONDS), 2, 500)) {
            String id = m.create(OWNER, job("T")).id();
            waitForState(m, id, "running");
            InvalidTransitionException e = assertThrows(InvalidTransitionException.class, () -> m.delete(OWNER, id));
            assertTrue(e.getMessage().contains("Cancel it first"));
            assertEquals("running", m.get(OWNER, id).state());
            gate.countDown();
            m.awaitIdle(WAIT);
        }
    }

    @Test
    void youCannotDeleteSomeoneElsesJob() throws Exception {
        try (JobManager m = manager((j, attempt, ctx) -> { }, 2, 500)) {
            String id = m.create(OWNER, job("T")).id();
            m.awaitIdle(WAIT);
            assertThrows(JobNotFoundException.class, () -> m.delete(OTHER, id));
            assertEquals("completed", m.get(OWNER, id).state());
        }
    }

    @Test
    void onlyOldFinishedJobsAreRemovedByTime() throws Exception {
        TestClock clock = TestClock.atRealNow();
        CountDownLatch gate = new CountDownLatch(1);
        try (JobManager m = manager((j, attempt, ctx) -> {
            if (j.title().equals("blocked")) {
                gate.await(5, TimeUnit.SECONDS);
            }
        }, clock)) {
            String oldJob = m.create(OWNER, job("old")).id();
            waitForState(m, oldJob, "completed");
            String blocked = m.create(OWNER, job("blocked")).id();
            waitForState(m, blocked, "running");
            clock.advance(Duration.ofHours(2));
            String newer = m.create(OWNER, job("new")).id();
            waitForState(m, newer, "completed");

            List<JobManager.JobRef> removed = m.removeFinishedBefore(clock.now().minus(Duration.ofHours(1)));
            assertEquals(List.of(new JobManager.JobRef(OWNER, oldJob)), removed);
            assertThrows(JobNotFoundException.class, () -> m.get(OWNER, oldJob));
            assertEquals("running", m.get(OWNER, blocked).state());          // unfinished: never removed
            assertEquals("completed", m.get(OWNER, newer).state());           // finished too recently
            gate.countDown();
            m.awaitIdle(WAIT);
        }
    }

    @Test
    void theOldestFinishedJobIsEvictedFirst() throws Exception {
        TestClock clock = TestClock.atRealNow();
        try (JobManager m = manager((j, attempt, ctx) -> { }, clock)) {
            String first = m.create(OWNER, job("1")).id();
            m.awaitIdle(WAIT);
            clock.advance(Duration.ofMinutes(5));
            String second = m.create(OTHER, job("2")).id();
            m.awaitIdle(WAIT);

            assertEquals(new JobManager.JobRef(OWNER, first), m.removeOldestFinished().orElseThrow());
            assertEquals(new JobManager.JobRef(OTHER, second), m.removeOldestFinished().orElseThrow());
            assertTrue(m.removeOldestFinished().isEmpty());
        }
    }

    @Test
    void allJobsListsEveryOwnersJobs() throws Exception {
        try (JobManager m = manager((j, attempt, ctx) -> { }, 2, 500)) {
            String a = m.create(OWNER, job("a")).id();
            String b = m.create(OTHER, job("b")).id();
            m.awaitIdle(WAIT);
            assertEquals(java.util.Set.of(new JobManager.JobRef(OWNER, a), new JobManager.JobRef(OTHER, b)),
                    m.allJobs());
        }
    }

    @Test
    void theRunnerIsToldWhoOwnsTheJobAndWhichJobItIs() throws Exception {
        List<String> seen = Collections.synchronizedList(new ArrayList<>());
        try (JobManager m = manager((j, attempt, ctx) -> seen.add(j.owner() + "/" + j.jobId()), 2, 500)) {
            String id = m.create(OWNER, job("T")).id();
            m.awaitIdle(WAIT);
            assertEquals(List.of(OWNER + "/" + id), seen);
        }
    }
}
