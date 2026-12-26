package dev.nextube.system;

import dev.nextube.core.DownloadLimits;
import dev.nextube.core.ToolStatus;
import dev.nextube.core.ToolVersions;
import dev.nextube.process.ProcessRunner;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Reports whether yt-dlp, ffmpeg, Deno and Tesseract can be started, their versions, and the upload limit. */
@Service
public class ToolStatusService {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final String ytDlpPath;
    private final String ffmpegPath;
    private final String denoPath;
    private final String tesseractPath;
    private final long maxUploadBytes;

    public ToolStatusService(@Value("${nextube.ytdlp.path:yt-dlp}") String ytDlpPath,
                             @Value("${nextube.ffmpeg.path:ffmpeg}") String ffmpegPath,
                             @Value("${nextube.deno.path:deno}") String denoPath,
                             @Value("${nextube.tesseract.path:tesseract}") String tesseractPath,
                             DownloadLimits limits) {
        this.ytDlpPath = ytDlpPath;
        this.ffmpegPath = ffmpegPath;
        this.denoPath = denoPath;
        this.tesseractPath = tesseractPath;
        this.maxUploadBytes = Math.max(0, limits.maxFileSizeBytes());
    }

    public ToolStatus status() {
        String ytDlp = ToolVersions.ytDlp(run(List.of(ytDlpPath, "--version")));
        String ffmpeg = ToolVersions.ffmpeg(run(List.of(ffmpegPath, "-version")));
        String deno = ToolVersions.deno(run(List.of(denoPath, "--version")));
        String tesseract = ToolVersions.tesseract(run(List.of(tesseractPath, "--version")));
        return new ToolStatus(ytDlp != null, ytDlp, ffmpeg != null, ffmpeg, deno != null, deno,
                tesseract != null, tesseract, maxUploadBytes);
    }

    private static String run(List<String> command) {
        try {
            ProcessRunner.Result result = ProcessRunner.run(command, TIMEOUT);
            return result.exitCode() == 0 ? result.stdout() : null;
        } catch (java.io.IOException | TimeoutException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }
}
