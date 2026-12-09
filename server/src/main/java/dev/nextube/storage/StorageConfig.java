package dev.nextube.storage;

import dev.nextube.core.DownloadLimits;
import dev.nextube.jobs.Janitor;
import dev.nextube.jobs.JobManager;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires storage, limits, signed links and the clean-up timer. Every value is a setting; see application.yml. */
@Configuration
public class StorageConfig {

    @Bean
    public JobStorage jobStorage(@Value("${nextube.data-dir:./data}") String dataDir) {
        return new JobStorage(Path.of(dataDir).resolve("sessions"));
    }

    /** Cookie files live next to the job folders, not inside them. They expire after {@code ttl-hours}. */
    @Bean(initMethod = "start", destroyMethod = "close")
    public CookieStore cookieStore(
            @Value("${nextube.data-dir:./data}") String dataDir,
            @Value("${nextube.cookies.ttl-hours:24}") int ttlHours) {
        return new CookieStore(Path.of(dataDir).resolve("cookies"), Duration.ofHours(ttlHours), Clock.systemUTC());
    }

    @Bean
    public DownloadLimits downloadLimits(
            @Value("${nextube.limits.max-items-per-job:100}") int maxItems,
            @Value("${nextube.limits.max-file-size-bytes:1073741824}") long maxFileSizeBytes,
            @Value("${nextube.limits.max-duration-seconds:14400}") int maxDurationSeconds,
            @Value("${nextube.limits.max-job-bytes:2147483648}") long maxJobBytes) {
        return new DownloadLimits(maxItems, maxFileSizeBytes, maxDurationSeconds, maxJobBytes);
    }

    @Bean
    public StorageQuota storageQuota(
            JobStorage storage,
            @Value("${nextube.storage.max-session-bytes:3221225472}") long maxSessionBytes,
            @Value("${nextube.storage.max-total-bytes:21474836480}") long maxTotalBytes) {
        return new StorageQuota(storage, new StorageQuota.Limits(maxSessionBytes, maxTotalBytes));
    }

    @Bean
    public DownloadLinks downloadLinks(
            @Value("${nextube.download-secret:}") String secret,
            @Value("${nextube.download-link-minutes:10}") int minutes) {
        return new DownloadLinks(DownloadLinks.secretFrom(secret), Clock.systemUTC(), Duration.ofMinutes(minutes));
    }

    @Bean(initMethod = "start", destroyMethod = "close")
    public Janitor janitor(
            JobManager jobs,
            JobStorage storage,
            @Value("${nextube.retention.hours:24}") int retentionHours,
            @Value("${nextube.retention.sweep-minutes:10}") int sweepMinutes,
            @Value("${nextube.retention.orphan-grace-minutes:15}") int orphanGraceMinutes,
            @Value("${nextube.storage.max-total-bytes:21474836480}") long maxTotalBytes) {
        return new Janitor(jobs, storage,
                new Janitor.Settings(Duration.ofHours(retentionHours), Duration.ofMinutes(sweepMinutes),
                        Duration.ofMinutes(orphanGraceMinutes), maxTotalBytes),
                Clock.systemUTC());
    }
}
