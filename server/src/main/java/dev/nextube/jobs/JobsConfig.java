package dev.nextube.jobs;

import dev.nextube.core.DownloadLimits;
import dev.nextube.download.DownloadRunner;
import dev.nextube.process.StreamingProcess;
import dev.nextube.storage.CookieStore;
import dev.nextube.storage.JobStorage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the job manager to the real yt-dlp runner. */
@Configuration
public class JobsConfig {

    @Bean(destroyMethod = "close")
    public JobManager jobManager(
            JobStorage storage,
            CookieStore cookies,
            DownloadLimits downloadLimits,
            @Value("${nextube.ytdlp.path:yt-dlp}") String ytDlpPath,
            @Value("${nextube.jobs.max-concurrent:2}") int maxConcurrent,
            @Value("${nextube.jobs.max-log-lines:500}") int maxLogLines,
            @Value("${nextube.jobs.max-active-per-owner:3}") int maxActivePerOwner,
            @Value("${nextube.jobs.max-active-total:100}") int maxActiveTotal) {
        DownloadRunner runner = new DownloadRunner(ytDlpPath, new StreamingProcess(), downloadLimits);
        return new JobManager((job, attempt, ctx) -> {
                    Path jobDir = storage.jobDir(JobStorage.keyOf(job.owner()), job.jobId());
                    // yt-dlp rewrites the cookie file it is given, so the job gets its own copy, and the
                    // copy is removed when the run ends, whatever the outcome
                    Path copy = jobDir.resolve("cookies.txt");
                    boolean useCookies = cookies.copyTo(job.owner(), copy);
                    try {
                        if (useCookies) {
                            ctx.log("[nextube] Using your uploaded cookies for this download.");
                        }
                        runner.run(job, ctx, jobDir, useCookies ? copy : null, null);
                    } finally {
                        try {
                            Files.deleteIfExists(copy);
                        } catch (IOException e) {
                            // the job folder is deleted with the job; nothing else to do
                        }
                    }
                },
                new JobManager.Limits(maxConcurrent, maxLogLines, maxActivePerOwner, maxActiveTotal));
    }
}
