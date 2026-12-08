package dev.nextube.jobs;

import dev.nextube.core.DownloadLimits;
import dev.nextube.download.DownloadRunner;
import dev.nextube.process.StreamingProcess;
import dev.nextube.storage.JobStorage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the job manager to the real yt-dlp runner. */
@Configuration
public class JobsConfig {

    @Bean(destroyMethod = "close")
    public JobManager jobManager(
            JobStorage storage,
            DownloadLimits downloadLimits,
            @Value("${nextube.ytdlp.path:yt-dlp}") String ytDlpPath,
            @Value("${nextube.jobs.max-concurrent:2}") int maxConcurrent,
            @Value("${nextube.jobs.max-log-lines:500}") int maxLogLines,
            @Value("${nextube.jobs.max-active-per-owner:3}") int maxActivePerOwner,
            @Value("${nextube.jobs.max-active-total:100}") int maxActiveTotal) {
        DownloadRunner runner = new DownloadRunner(ytDlpPath, new StreamingProcess(), downloadLimits);
        return new JobManager((job, attempt, ctx) -> runner.run(job, ctx,
                        storage.jobDir(JobStorage.keyOf(job.owner()), job.jobId()), null, null),
                new JobManager.Limits(maxConcurrent, maxLogLines, maxActivePerOwner, maxActiveTotal));
    }
}
