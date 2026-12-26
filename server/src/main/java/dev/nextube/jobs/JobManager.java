package dev.nextube.jobs;

import dev.nextube.core.DownloadOptions;
import dev.nextube.core.FailureAdvice;
import dev.nextube.core.JobInterruptedException;
import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import dev.nextube.download.DownloadContext;
import dev.nextube.code.CodeRunner;
import dev.nextube.convert.ConvertRunner;
import dev.nextube.download.DownloadJob;
import dev.nextube.transcripts.TranscriptRunner;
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
import java.util.Optional;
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
 * once. Jobs live only in this map, so a restart loses them: there is no database, on purpose.
 *
 * <p>There are no accounts. Each job belongs to an anonymous owner id (see {@code SessionId}); every
 * method takes the caller's id, and a job that belongs to someone else is reported as not found. The
 * number of unfinished jobs is capped per owner and for the whole server.
 *
 * <p>Every change to a job happens under one lock, and the lock is never held while a runner works.
 * A scheduled run carries a run id; pausing or cancelling a queued job bumps the id, so the pending run
 * finds out it was superseded and does nothing.
 */
public final class JobManager implements AutoCloseable {

    /** Identifies a job from outside: who owns it and its id. */
    public record JobRef(String owner, String id) {
    }

    /** What it takes to create a job. */
    public record NewJob(String sourceUrl, String title, String sourceType, DownloadOptions options,
                         String formatLabel, String thumbnail, TranscriptRunner.TranscriptJob transcript,
                         CodeRunner.CodeJob code, ConvertRunner.ConvertJob convert) {

        /** A code job. */
        public NewJob(String sourceUrl, String title, String sourceType, DownloadOptions options,
                      String formatLabel, String thumbnail, TranscriptRunner.TranscriptJob transcript,
                      CodeRunner.CodeJob code) {
            this(sourceUrl, title, sourceType, options, formatLabel, thumbnail, transcript, code, null);
        }

        /** A transcript job. */
        public NewJob(String sourceUrl, String title, String sourceType, DownloadOptions options,
                      String formatLabel, String thumbnail, TranscriptRunner.TranscriptJob transcript) {
            this(sourceUrl, title, sourceType, options, formatLabel, thumbnail, transcript, null, null);
        }

        /** A download job. */
        public NewJob(String sourceUrl, String title, String sourceType, DownloadOptions options,
                      String formatLabel, String thumbnail) {
            this(sourceUrl, title, sourceType, options, formatLabel, thumbnail, null, null, null);
        }
    }

    /**
     * @param maxConcurrent     jobs that run at the same time
     * @param maxLogLines       log lines kept per job
     * @param maxActivePerOwner unfinished (queued, running or paused) jobs one owner may have
     * @param maxActiveTotal    unfinished jobs the whole server accepts
     */
    public record Limits(int maxConcurrent, int maxLogLines, int maxActivePerOwner, int maxActiveTotal) {

        public Limits {
            if (maxConcurrent < 1 || maxActivePerOwner < 1 || maxActiveTotal < 1) {
                throw new IllegalArgumentException("limits must be at least 1");
            }
            maxLogLines = Math.max(1, maxLogLines);
        }

        public static Limits defaults() {
            return new Limits(2, 500, 3, 100);
        }
    }

    private enum Stop { NONE, PAUSE, CANCEL }

    /** Mutable; touched only under {@code lock} (except {@code stopRequested}, which workers read). */
    private static final class Job {
        final String id;
        final String owner;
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
        Instant finishedInstant;
        int attempts;
        int runId;
        volatile Stop stopRequested = Stop.NONE;

        Job(String id, String owner, long sequence, NewJob spec, String createdAt) {
            this.id = id;
            this.owner = owner;
            this.sequence = sequence;
            this.spec = spec;
            this.createdAt = createdAt;
        }
    }

    private final JobRunner runner;
    private final Semaphore slots;
    private final Limits limits;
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

    public JobManager(JobRunner runner, Limits limits) {
        this(runner, limits, Clock.systemUTC(), System::nanoTime, Duration.ofMillis(500));
    }

    JobManager(JobRunner runner, Limits limits, Clock clock, LongSupplier nanoClock,
               Duration progressInterval) {
        this.runner = runner;
        this.limits = limits;
        this.slots = new Semaphore(limits.maxConcurrent());
        this.maxLogLines = limits.maxLogLines();
        this.clock = clock;
        this.nanoClock = nanoClock;
        this.progressIntervalNanos = progressInterval.toNanos();
    }

    // ---- public API ---------------------------------------------------------------------

    public JobView create(String owner, NewJob spec) {
        synchronized (lock) {
            checkRoomFor(owner);
            Job job = new Job(newId(), owner, nextSequence++, spec, now());
            jobs.put(job.id, job);
            schedule(job);
            return view(job);
        }
    }

    public static String newId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    /** Lists files that are already in place (an upload) as a finished job. {@code id} comes from {@link #newId()}. */
    public JobView addFinished(String owner, String id, NewJob spec) {
        synchronized (lock) {
            Job job = new Job(id, owner, nextSequence++, spec, now());
            job.state = JobState.COMPLETED;
            job.progress = 100.0;
            markFinished(job);
            jobs.put(id, job);
            return view(job);
        }
    }

    public JobView get(String owner, String id) {
        synchronized (lock) {
            return view(find(owner, id));
        }
    }

    /** The owner's jobs, newest first. */
    public List<JobView> list(String owner) {
        synchronized (lock) {
            return jobs.values().stream()
                    .filter(j -> j.owner.equals(owner))
                    .sorted(Comparator.comparingLong((Job j) -> j.sequence).reversed())
                    .map(this::view)
                    .toList();
        }
    }

    public JobView pause(String owner, String id) {
        synchronized (lock) {
            Job job = find(owner, id);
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

    public JobView resume(String owner, String id) {
        synchronized (lock) {
            Job job = find(owner, id);
            if (job.state != JobState.PAUSED) {
                throw new InvalidTransitionException("Cannot resume a " + job.state.json() + " job");
            }
            setState(job, JobState.QUEUED);
            schedule(job);
            return view(job);
        }
    }

    public JobView cancel(String owner, String id) {
        synchronized (lock) {
            Job job = find(owner, id);
            switch (job.state) {
                case RUNNING -> {
                    if (job.stopRequested == Stop.NONE) {
                        job.stopRequested = Stop.CANCEL;
                        applyLog(job, "[nextube] Cancel requested");
                    }
                }
                case QUEUED, PAUSED -> {
                    job.runId++;
                    markFinished(job);
                    setState(job, JobState.CANCELLED);
                }
                default -> throw new InvalidTransitionException("Cannot cancel a " + job.state.json() + " job");
            }
            return view(job);
        }
    }

    public JobView retry(String owner, String id) {
        synchronized (lock) {
            Job job = find(owner, id);
            if (job.state != JobState.FAILED && job.state != JobState.CANCELLED) {
                throw new InvalidTransitionException("Cannot retry a " + job.state.json() + " job");
            }
            checkRoomFor(owner); // a retried job is unfinished again
            job.failureReason = null;
            job.failureFix = null;
            job.finishedAt = null;
            job.finishedInstant = null;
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
     * Removes a finished job from the list. The caller deletes its files.
     *
     * @throws InvalidTransitionException when the job has not finished: cancel it first
     */
    public JobRef delete(String owner, String id) {
        synchronized (lock) {
            Job job = find(owner, id);
            if (!job.state.isTerminal()) {
                throw new InvalidTransitionException("Cannot delete a " + job.state.json()
                        + " job. Cancel it first.");
            }
            jobs.remove(job.id);
            return new JobRef(job.owner, job.id);
        }
    }

    /** Removes every finished job that finished before {@code cutoff}. The caller deletes their files. */
    public List<JobRef> removeFinishedBefore(Instant cutoff) {
        synchronized (lock) {
            List<JobRef> removed = new ArrayList<>();
            var iterator = jobs.values().iterator();
            while (iterator.hasNext()) {
                Job job = iterator.next();
                if (job.state.isTerminal() && job.finishedInstant != null
                        && job.finishedInstant.isBefore(cutoff)) {
                    iterator.remove();
                    removed.add(new JobRef(job.owner, job.id));
                }
            }
            return removed;
        }
    }

    /** Removes the job that has been finished longest, if any; used to free disk space. */
    public Optional<JobRef> removeOldestFinished() {
        synchronized (lock) {
            Optional<Job> oldest = jobs.values().stream()
                    .filter(j -> j.state.isTerminal() && j.finishedInstant != null)
                    .min(Comparator.comparing((Job j) -> j.finishedInstant));
            oldest.ifPresent(j -> jobs.remove(j.id));
            return oldest.map(j -> new JobRef(j.owner, j.id));
        }
    }

    /** Every job that exists, of every owner (for finding folders that no job points at). */
    public Set<JobRef> allJobs() {
        synchronized (lock) {
            Set<JobRef> all = new java.util.HashSet<>();
            jobs.values().forEach(j -> all.add(new JobRef(j.owner, j.id)));
            return all;
        }
    }

    /**
     * Starts listening to a job. The snapshot and the event queue are consistent: every change after the
     * snapshot arrives in the queue. Close the subscription when done.
     */
    public Subscription subscribe(String owner, String id) {
        synchronized (lock) {
            Job job = find(owner, id);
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

    /** A job that belongs to someone else is reported exactly like one that does not exist. */
    private Job find(String owner, String id) {
        Job job = jobs.get(id);
        if (job == null || !job.owner.equals(owner)) {
            throw new JobNotFoundException(id);
        }
        return job;
    }

    private static boolean unfinished(Job job) {
        return job.state == JobState.QUEUED || job.state == JobState.RUNNING || job.state == JobState.PAUSED;
    }

    /** Refuses a new unfinished job when this owner, or the whole server, is at its limit. */
    private void checkRoomFor(String owner) {
        int mine = 0;
        int all = 0;
        for (Job job : jobs.values()) {
            if (unfinished(job)) {
                all++;
                if (job.owner.equals(owner)) {
                    mine++;
                }
            }
        }
        if (mine >= limits.maxActivePerOwner()) {
            throw new NextubeException(ReasonCode.LIMIT_REACHED, "You already have " + mine
                    + " downloads in progress. Wait for one to finish, or cancel one, then try again.");
        }
        if (all >= limits.maxActiveTotal()) {
            throw new NextubeException(ReasonCode.LIMIT_REACHED,
                    "The server is busy right now. Please try again in a few minutes.");
        }
    }

    private void markFinished(Job job) {
        Instant at = Instant.now(clock);
        job.finishedInstant = at;
        job.finishedAt = at.truncatedTo(ChronoUnit.SECONDS).toString();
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
                work = new DownloadJob(job.spec.sourceUrl(), runTitle, job.spec.options(), job.owner, job.id,
                        job.spec.transcript(), job.spec.code(), job.spec.convert());
            }
            try {
                runner.run(work, attempt, new Context(job));
                synchronized (lock) {
                    job.stopRequested = Stop.NONE;
                    job.progress = 100.0;
                    job.speed = "--";
                    job.eta = "--";
                    markFinished(job);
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
                        markFinished(job);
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
                    markFinished(job);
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
