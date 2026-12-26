package dev.nextube.jobs;

import dev.nextube.core.DownloadLimits;
import dev.nextube.download.DownloadRunner;
import dev.nextube.process.StreamingProcess;
import dev.nextube.code.CodeRunner;
import dev.nextube.code.ScreenReader;
import dev.nextube.convert.ConvertRunner;
import dev.nextube.storage.CookieStore;
import dev.nextube.storage.JobStorage;
import dev.nextube.download.Sleeper;
import dev.nextube.transcripts.TranscriptRunner;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.json.JsonParser;
import org.springframework.boot.json.JsonParserFactory;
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
            @Value("${nextube.ffmpeg.path:ffmpeg}") String ffmpegPath,
            @Value("${nextube.tesseract.path:tesseract}") String tesseractPath,
            @Value("${nextube.proxy:}") String proxySetting,
            @Value("${nextube.jobs.max-concurrent:2}") int maxConcurrent,
            @Value("${nextube.jobs.max-log-lines:500}") int maxLogLines,
            @Value("${nextube.jobs.max-active-per-owner:3}") int maxActivePerOwner,
            @Value("${nextube.jobs.max-active-total:100}") int maxActiveTotal) {
        // Operator-level proxy for every yt-dlp call (NEXTUBE_PROXY), for hosts whose address YouTube blocks.
        String proxy = proxySetting == null || proxySetting.isBlank() ? null : proxySetting.strip();
        StreamingProcess process = new StreamingProcess();
        DownloadRunner runner = new DownloadRunner(ytDlpPath, process, downloadLimits);
        JsonParser json = JsonParserFactory.getJsonParser();
        TranscriptRunner transcripts = new TranscriptRunner(ytDlpPath, process, json::parseMap, Sleeper.REAL);
        CodeRunner codeRunner = new CodeRunner(ytDlpPath, process, json::parseMap, Sleeper.REAL,
                new ScreenReader(ffmpegPath, tesseractPath, process), downloadLimits);
        ConvertRunner convertRunner = new ConvertRunner(ffmpegPath, process);
        return new JobManager((job, attempt, ctx) -> {
                    Path jobDir = storage.jobDir(JobStorage.keyOf(job.owner()), job.jobId());
                    // yt-dlp rewrites the cookie file it is given, so the job gets its own copy, and the
                    // copy is removed when the run ends, whatever the outcome
                    Path copy = jobDir.resolve("cookies.txt");
                    // convert jobs never talk to YouTube, so they get no cookies (and no misleading log line)
                    boolean useCookies = job.convert() == null && cookies.copyTo(job.owner(), copy);
                    try {
                        if (useCookies) {
                            ctx.log("[nextube] Using your uploaded cookies for this job.");
                        }
                        Path cookieFile = useCookies ? copy : null;
                        if (job.transcript() != null) {
                            transcripts.run(job.transcript(), ctx, jobDir, cookieFile, proxy).requireTranscripts();
                        } else if (job.convert() != null) {
                            convertRunner.run(job.convert(), ctx, jobDir).requireConverted();
                        } else if (job.code() != null) {
                            codeRunner.run(job.code(), ctx, jobDir, cookieFile, proxy).requireFiles();
                        } else {
                            runner.run(job, ctx, jobDir, cookieFile, proxy);
                        }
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
