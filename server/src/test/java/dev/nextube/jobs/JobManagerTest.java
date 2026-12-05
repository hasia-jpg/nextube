package dev.nextube.jobs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nextube.core.DownloadOptions;
import dev.nextube.core.JobInterruptedException;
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

    private static JobManager.NewJob job(String title) {
        return new JobManager.NewJob(URL, title, "Video", DownloadOptions.defaults(), "Best quality · MP4", "");
    }

    private static JobManager manager(JobRunner runner, int maxConcurrent, int maxLogLines) {
        return new JobManager(runner, maxConcurrent, maxLogLines, Clock.systemUTC(), System::nanoTime,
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
        waitFor(() -> m.get(id).state().equals(state));
    }

    private static List<JobEvent> drain(Subscription s) {
        List<JobEvent> events = new ArrayList<>();
        s.events().drainTo(events);
        return events;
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
            JobView created = m.create(job("T"));
            assertTrue(created.state().equals("queued") || created.state().equals("running"));
            waitForState(m, created.id(), "running");
            Subscription sub = m.subscribe(created.id());
            assertEquals("running", sub.snapshot().state());
            go.countDown();
            m.awaitIdle(WAIT);

            JobView done = m.get(created.id());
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
            JobView created = m.create(job("T"));
            m.awaitIdle(WAIT);
            JobView failed = m.get(created.id());
            assertEquals("failed", failed.state());
            assertTrue(failed.failureReason().contains("403"));
            assertFalse(failed.failureFix().isBlank());
            assertTrue(failed.logs().stream().anyMatch(l -> l.startsWith("[error] ERROR: HTTP Error 403")));
            assertTrue(failed.finishedAt() != null);

            m.retry(created.id());
            assertNull(m.get(created.id()).failureReason());
            m.awaitIdle(WAIT);
            assertEquals("completed", m.get(created.id()).state());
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
            String id = m.create(job("T")).id();
            waitForState(m, id, "running");
            m.pause(id);
            m.awaitIdle(WAIT);
            assertEquals("paused", m.get(id).state());
            assertTrue(m.get(id).logs().contains("[nextube] Pause requested"));
            m.resume(id);
            m.awaitIdle(WAIT);
            assertEquals("completed", m.get(id).state());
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
            String id = m.create(job("T")).id();
            waitForState(m, id, "running");
            m.cancel(id);
            m.awaitIdle(WAIT);
            assertEquals("cancelled", m.get(id).state());
            assertTrue(m.get(id).finishedAt() != null);

            JobView retried = m.retry(id);   // cancelled jobs can be retried
            assertEquals("queued", retried.state());
            assertEquals(0.0, retried.progress());
            assertNull(retried.finishedAt());
            m.cancel(id);                    // works whether the retry is still queued or already running
            m.awaitIdle(WAIT);
            assertEquals("cancelled", m.get(id).state());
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
            String a = m.create(job("A")).id();
            String b = m.create(job("B")).id();
            waitForState(m, a, "running");
            assertEquals("queued", m.get(b).state());
            assertEquals("paused", m.pause(b).state());
            gate.countDown();
            m.awaitIdle(WAIT);
            assertEquals("completed", m.get(a).state());
            assertEquals("paused", m.get(b).state());
            assertEquals(0, runsOfB.get());
            m.resume(b);
            m.awaitIdle(WAIT);
            assertEquals("completed", m.get(b).state());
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
            String a = m.create(job("A")).id();
            String b = m.create(job("B")).id();
            waitForState(m, a, "running");
            assertEquals("cancelled", m.cancel(b).state());
            gate.countDown();
            m.awaitIdle(WAIT);
            assertEquals("cancelled", m.get(b).state());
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
                m.create(job("T" + i));
            }
            m.awaitIdle(WAIT);
            assertEquals(2, peak.get());
            assertEquals(5, m.list().size());
            assertTrue(m.list().stream().allMatch(v -> v.state().equals("completed")));
        }
    }

    @Test
    void invalidTransitionsAndMissingJobs() throws Exception {
        try (JobManager m = manager((j, attempt, ctx) -> { }, 2, 500)) {
            String id = m.create(job("T")).id();
            m.awaitIdle(WAIT);
            assertThrows(InvalidTransitionException.class, () -> m.pause(id));
            assertThrows(InvalidTransitionException.class, () -> m.resume(id));
            assertThrows(InvalidTransitionException.class, () -> m.cancel(id));
            assertThrows(InvalidTransitionException.class, () -> m.retry(id));
            assertEquals("Cannot pause a completed job",
                    assertThrows(InvalidTransitionException.class, () -> m.pause(id)).getMessage());
            assertThrows(JobNotFoundException.class, () -> m.get("nope"));
            assertThrows(JobNotFoundException.class, () -> m.subscribe("nope"));
        }
    }

    @Test
    void logsAreCapped() throws Exception {
        try (JobManager m = manager((j, attempt, ctx) -> {
            for (int i = 0; i < 50; i++) {
                ctx.log("line " + i);
            }
        }, 2, 10)) {
            String id = m.create(job("T")).id();
            m.awaitIdle(WAIT);
            List<String> logs = m.get(id).logs();
            assertEquals(10, logs.size());
            assertEquals("[done] Finished", logs.get(logs.size() - 1));
        }
    }

    @Test
    void listIsNewestFirst() throws Exception {
        try (JobManager m = manager((j, attempt, ctx) -> { }, 2, 500)) {
            String first = m.create(job("first")).id();
            String second = m.create(job("second")).id();
            m.awaitIdle(WAIT);
            assertEquals(List.of(second, first), m.list().stream().map(JobView::id).toList());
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
        }, 2, 500, Clock.systemUTC(), () -> clock[0], Duration.ofMillis(500))) {
            String id = m.create(job("T")).id();
            waitForState(m, id, "running");
            Subscription sub = m.subscribe(id);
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
            String id = m.create(job("T")).id();
            waitForState(m, id, "running");
            Subscription sub = m.subscribe(id);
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
            m.create(job(URL));
            m.create(job("Python for beginners"));
            m.awaitIdle(WAIT);
            assertTrue(seen.contains("null"));
            assertTrue(seen.contains("Python for beginners"));
        }
    }

    @Test
    void subscriptionSnapshotIsTakenTogetherWithRegistration() throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        try (JobManager m = manager((j, attempt, ctx) -> go.await(), 2, 500)) {
            String id = m.create(job("T")).id();
            waitForState(m, id, "running");
            Subscription sub = m.subscribe(id);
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
            String id = m.create(job("T")).id();
            waitForState(m, id, "running");
            Subscription sub = m.subscribe(id);
            go.countDown();
            m.awaitIdle(WAIT);
            List<JobEvent> events = drain(sub);
            assertEquals(EventBus.QUEUE_CAPACITY, events.size());
            JobEvent last = events.get(events.size() - 1);
            assertTrue(last instanceof StateEvent s && s.state().equals("completed"));
        }
    }
}
