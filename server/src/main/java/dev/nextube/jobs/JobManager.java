package dev.nextube.jobs;

import dev.nextube.core.DownloadOptions;
import dev.nextube.core.FailureAdvice;
import dev.nextube.core.JobInterruptedException;
import dev.nextube.download.DownloadContext;
import dev.nextube.download.DownloadJob;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.LongSupplier;

/**
 * In-memory job queue and state machine (port of the Python {@code JobManager}): queued, running, paused,
 * completed, failed, cancelled; pause, resume, cancel, retry; live events; a limit on how many jobs run at
 * once. State is lost on restart; the PostgreSQL job table replaces the map later.
 *
 * <p>Every change to a job happens under one lock, and the lock is never held while a runner works.
 * A scheduled run carries a run id; pausing or cancelling a queued job bumps the id, so the pending run
 * finds out it was superseded and does nothing.
 */
public final class JobManager implements AutoCloseable {

    /** What it takes to create a job. */
    public record NewJob(String sourceUrl, String title, String sourceType, DownloadOptions options,
                         String formatLabel, String thumbnail) {
    }

    private enum Stop { NONE, PAUSE, CANCEL }

    /** Mutable; touched only under {@code lock} (except {@code stopRequested}, which workers read). */
    private static final class Job {
        final String id;
        final long sequence;
        final NewJob spec;
        final String createdAt;
        JobState state = JobState.QUEUED;
        double progress;
        String speed = "--";
        String eta = "--";
        final Deque<String> logs = new ArrayDeque<>();
        String failureReason;
        String failureFix;
        String finishedAt;
        int attempts;
        int runId;
        volatile Stop stopRequested = Stop.NONE;

        Job(String id, long sequence, NewJob spec, String createdAt) {
            this.id = id;
            this.sequence = sequence;
            this.spec = spec;
            this.createdAt = createdAt;
        }
    }

    private final JobRunner runner;
    private final Semaphore slots;
    private final int maxLogLines;
    private final Clock clock;
    private final LongSupplier nanoClock;
    private final long progressIntervalNanos;

    private final Object lock = new Object();
    private final Map<String, Job> jobs = new LinkedHashMap<>();
    private long nextSequence;
    private final EventBus bus = new EventBus();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Set<CompletableFuture<Void>> tasks = ConcurrentHashMap.newKeySet();

    public JobManager(JobRunner runner, int maxConcurrent, int maxLogLines) {
        this(runner, maxConcurrent, maxLogLines, Clock.systemUTC(), System::nanoTime,
                Duration.ofMillis(500));
    }

    JobManager(JobRunner runner, int maxConcurrent, int maxLogLines, Clock clock, LongSupplier nanoClock,
               Duration progressInterval) {
        if (maxConcurrent < 1) {
            throw new IllegalArgumentException("maxConcurrent must be at least 1");
        }
        this.runner = runner;
        this.slots = new Semaphore(maxConcurrent);
        this.maxLogLines = Math.max(1, maxLogLines);
        this.clock = clock;
        this.nanoClock = nanoClock;
        this.progressIntervalNanos = progressInterval.toNanos();
    }

    // ---- public API ---------------------------------------------------------------------

    public JobView create(NewJob spec) {
        synchronized (lock) {
            Job job = new Job(UUID.randomUUID().toString().replace("-", "").substring(0, 12),
                    nextSequence++, spec, now());
            jobs.put(job.id, job);
            schedule(job);
            return view(job);
        }
    }

    public JobView get(String id) {
        synchronized (lock) {
            return view(find(id));
        }
    }

    /** Newest first. */
    public List<JobView> list() {
        synchronized (lock) {
            return jobs.values().stream()
                    .sorted(Comparator.comparingLong((Job j) -> j.sequence).reversed())
                    .map(this::view)
                    .toList();
        }
    }

    public JobView pause(String id) {
        synchronized (lock) {
            Job job = find(id);
            switch (job.state) {
                case RUNNING -> {
                    if (job.stopRequested == Stop.NONE) {
                        job.stopRequested = Stop.PAUSE;
                        applyLog(job, "[nextube] Pause requested");
                    }
                }
                case QUEUED -> {
                    job.runId++; // invalidates the pending scheduled run
                    setState(job, JobState.PAUSED);
                }
                default -> throw new InvalidTransitionException("Cannot pause a " + job.state.json() + " job");
            }
            return view(job);
        }
    }

    public JobView resume(String id) {
        synchronized (lock) {
            Job job = find(id);
            if (job.state != JobState.PAUSED) {
                throw new InvalidTransitionException("Cannot resume a " + job.state.json() + " job");
            }
            setState(job, JobState.QUEUED);
            schedule(job);
            return view(job);
        }
    }

    public JobView cancel(String id) {
        synchronized (lock) {
            Job job = find(id);
            switch (job.state) {
                case RUNNING -> {
                    if (job.stopRequested == Stop.NONE) {
                        job.stopRequested = Stop.CANCEL;
                        applyLog(job, "[nextube] Cancel requested");
                    }
                }
                case QUEUED, PAUSED -> {
                    job.runId++;
                    job.finishedAt = now();
                    setState(job, JobState.CANCELLED);
                }
                default -> throw new InvalidTransitionException("Cannot cancel a " + job.state.json() + " job");
            }
            return view(job);
        }
    }

    public JobView retry(String id) {
        synchronized (lock) {
            Job job = find(id);
            if (job.state != JobState.FAILED && job.state != JobState.CANCELLED) {
                throw new InvalidTransitionException("Cannot retry a " + job.state.json() + " job");
            }
            job.failureReason = null;
            job.failureFix = null;
            job.finishedAt = null;
            job.progress = 0.0;
            job.speed = "--";
            job.eta = "--";
            applyLog(job, "[nextube] Retrying (finished items are skipped)");
            setState(job, JobState.QUEUED);
            schedule(job);
            return view(job);
        }
    }

    /**
     * Starts listening to a job. The snapshot and the event queue are consistent: every change after the
     * snapshot arrives in the queue. Close the subscription when done.
     */
    public Subscription subscribe(String id) {
        synchronized (lock) {
            Job job = find(id);
            var queue = bus.subscribe(job.id);
            return new Subscription(view(job), queue, () -> bus.unsubscribe(job.id, queue));
        }
    }

    /** Waits until every scheduled run has finished. For tests and orderly shutdown. */
    public void awaitIdle(Duration timeout) throws InterruptedException, TimeoutException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            var running = tasks.stream().filter(f -> !f.isDone()).toArray(CompletableFuture[]::new);
            if (running.length == 0) {
                return;
            }
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                throw new TimeoutException("Jobs still running after " + timeout);
            }
            try {
                CompletableFuture.allOf(running).get(remaining, TimeUnit.NANOSECONDS);
            } catch (ExecutionException ignored) {
                // a run's own failure was already recorded on its job
            }
        }
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }

    // ---- internals (call with the lock held unless stated) --------------------------------

    private Job find(String id) {
        Job job = jobs.get(id);
        if (job == null) {
            throw new JobNotFoundException(id);
        }
        return job;
    }

    private String now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.SECONDS).toString();
    }

    private JobView view(Job job) {
        return new JobView(job.id, job.spec.title(), job.spec.sourceType(), job.spec.sourceUrl(),
                job.spec.formatLabel(), job.progress, job.speed, job.eta, job.state.json(),
                new ArrayList<>(job.logs), job.failureReason, job.failureFix, job.createdAt,
                job.finishedAt, job.spec.thumbnail() == null ? "" : job.spec.thumbnail());
    }

    private void schedule(Job job) {
        int runId = ++job.runId;
        CompletableFuture<Void> task = CompletableFuture.runAsync(() -> runJob(job, runId), executor);
        tasks.add(task);
        task.whenComplete((result, error) -> tasks.remove(task));
    }

    private void setState(Job job, JobState state) {
        job.state = state;
        bus.publish(JobEvent.state(job.id, state.json(), job.progress));
    }

    private void applyLog(Job job, String line) {
        job.logs.addLast(line);
        while (job.logs.size() > maxLogLines) {
            job.logs.removeFirst();
        }
        bus.publish(JobEvent.log(job.id, line));
    }

    private void applyProgress(Job job, double percent, String speed, String eta) {
        job.progress = Math.max(0.0, Math.min(100.0, percent));
        job.speed = speed;
        job.eta = eta;
        bus.publish(JobEvent.progress(job.id, job.progress, speed, eta));
    }

    /** Runs on a worker thread; takes the lock only for short state changes. */
    private void runJob(Job job, int runId) {
        try {
            slots.acquire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        try {
            int attempt;
            DownloadJob work;
            synchronized (lock) {
                if (job.state != JobState.QUEUED || job.runId != runId) {
                    return; // paused, cancelled or superseded while waiting
                }
                job.stopRequested = Stop.NONE;
                attempt = ++job.attempts;
                setState(job, JobState.RUNNING);
                // With no title given the job's title is just its link; let the runner name the folder
                // after the video, playlist or channel instead.
                String runTitle = job.spec.title().equals(job.spec.sourceUrl()) ? null : job.spec.title();
                work = new DownloadJob(job.spec.sourceUrl(), runTitle, job.spec.options());
            }
            try {
                runner.run(work, attempt, new Context(job));
                synchronized (lock) {
                    job.stopRequested = Stop.NONE;
                    job.progress = 100.0;
                    job.speed = "--";
                    job.eta = "--";
                    job.finishedAt = now();
                    applyLog(job, "[done] Finished");
                    setState(job, JobState.COMPLETED);
                }
            } catch (JobInterruptedException e) {
                synchronized (lock) {
                    if (job.stopRequested == Stop.PAUSE) {
                        job.stopRequested = Stop.NONE;
                        setState(job, JobState.PAUSED);
                    } else {
                        job.stopRequested = Stop.NONE;
                        job.finishedAt = now();
                        setState(job, JobState.CANCELLED);
                    }
                }
            } catch (Throwable t) {
                String message = t.getMessage() != null ? t.getMessage() : t.toString();
                FailureAdvice advice = FailureAdvice.classify(message);
                synchronized (lock) {
                    job.failureReason = advice.reason();
                    job.failureFix = advice.fix();
                    applyLog(job, "[error] " + message);
                    job.stopRequested = Stop.NONE;
                    job.finishedAt = now();
                    setState(job, JobState.FAILED);
                }
            }
        } finally {
            slots.release();
        }
    }

    /** What the runner sees. Safe to call from the worker thread. */
    private final class Context implements DownloadContext {
        private final Job job;
        private long lastProgress;
        private boolean reported;

        Context(Job job) {
            this.job = job;
        }

        @Override
        public void log(String message) {
            synchronized (lock) {
                applyLog(job, String.valueOf(message));
            }
        }

        @Override
        public void progress(double percent, String speed, String eta) {
            long now = nanoClock.getAsLong();
            if (percent < 100 && reported && now - lastProgress < progressIntervalNanos) {
                return;
            }
            reported = true;
            lastProgress = now;
            synchronized (lock) {
                applyProgress(job, percent, speed, eta);
            }
        }

        @Override
        public boolean shouldStop() {
            return job.stopRequested != Stop.NONE;
        }
    }
}
