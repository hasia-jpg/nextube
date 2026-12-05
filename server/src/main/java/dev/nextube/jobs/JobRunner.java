package dev.nextube.jobs;

import dev.nextube.download.DownloadContext;
import dev.nextube.download.DownloadJob;

/** Does the actual work of a job. Runs on its own thread; may block for a long time. */
@FunctionalInterface
public interface JobRunner {

    /**
     * @param attempt 1 for the first run, 2 after a retry or resume, and so on
     * @throws dev.nextube.core.JobInterruptedException when it stopped because {@code ctx.shouldStop()}
     *                                                   turned true (the job becomes paused or cancelled)
     * @throws Exception                                any other exception fails the job
     */
    void run(DownloadJob job, int attempt, DownloadContext ctx) throws Exception;
}
