package dev.nextube.jobs;

import dev.nextube.download.DownloadRunner;
import dev.nextube.process.StreamingProcess;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the job manager to the real yt-dlp runner. */
@Configuration
public class JobsConfig {

    @Bean(destroyMethod = "close")
    public JobManager jobManager(
            @Value("${nextube.ytdlp.path:yt-dlp}") String ytDlpPath,
            @Value("${nextube.data-dir:./data}") String dataDir,
            @Value("${nextube.jobs.max-concurrent:2}") int maxConcurrent,
            @Value("${nextube.jobs.max-log-lines:500}") int maxLogLines,
            @Value("${nextube.jobs.max-active-per-owner:3}") int maxActivePerOwner,
            @Value("${nextube.jobs.max-active-total:100}") int maxActiveTotal) {
        DownloadRunner runner = new DownloadRunner(ytDlpPath, new StreamingProcess());
        Path data = Path.of(dataDir).toAbsolutePath().normalize();
        return new JobManager((job, attempt, ctx) -> runner.run(job, ctx, data, null, null),
                new JobManager.Limits(maxConcurrent, maxLogLines, maxActivePerOwner, maxActiveTotal));
    }
}
