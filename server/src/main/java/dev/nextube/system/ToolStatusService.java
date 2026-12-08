package dev.nextube.system;

import dev.nextube.core.ToolStatus;
import dev.nextube.core.ToolVersions;
import dev.nextube.process.ProcessRunner;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Reports whether yt-dlp, ffmpeg and Deno can be started, and their versions. */
@Service
public class ToolStatusService {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final String ytDlpPath;
    private final String ffmpegPath;
    private final String denoPath;

    public ToolStatusService(@Value("${nextube.ytdlp.path:yt-dlp}") String ytDlpPath,
                             @Value("${nextube.ffmpeg.path:ffmpeg}") String ffmpegPath,
                             @Value("${nextube.deno.path:deno}") String denoPath) {
        this.ytDlpPath = ytDlpPath;
        this.ffmpegPath = ffmpegPath;
        this.denoPath = denoPath;
    }

    public ToolStatus status() {
        String ytDlp = ToolVersions.ytDlp(run(List.of(ytDlpPath, "--version")));
        String ffmpeg = ToolVersions.ffmpeg(run(List.of(ffmpegPath, "-version")));
        String deno = ToolVersions.deno(run(List.of(denoPath, "--version")));
        return new ToolStatus(ytDlp != null, ytDlp, ffmpeg != null, ffmpeg, deno != null, deno);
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
