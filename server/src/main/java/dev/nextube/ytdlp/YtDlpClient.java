package dev.nextube.ytdlp;

import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import dev.nextube.core.YtDlpErrors;
import dev.nextube.process.ProcessRunner;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Thin wrapper that runs yt-dlp as an external process. */
@Component
public class YtDlpClient {

    private static final Logger log = LoggerFactory.getLogger(YtDlpClient.class);

    private final String executable;
    private final Duration timeout;
    private final String proxy;

    public YtDlpClient(@Value("${nextube.ytdlp.path:yt-dlp}") String executable,
                       @Value("${nextube.ytdlp.timeout-seconds:60}") long timeoutSeconds,
                       @Value("${nextube.proxy:}") String proxy) {
        this.executable = executable;
        this.timeout = Duration.ofSeconds(timeoutSeconds);
        this.proxy = proxy == null ? "" : proxy.strip();
    }

    /**
     * Returns yt-dlp's JSON for a link without downloading anything. The URL must already be
     * validated and canonical.
     *
     * @param flat        list playlist entries without reading every video (fast)
     * @param playlistEnd stop after this many entries, or null for no limit
     * @param noPlaylist  treat a video link as only that video
     */
    public String dumpJson(String url, boolean flat, Integer playlistEnd, boolean noPlaylist) {
        return dumpJson(url, flat, playlistEnd, noPlaylist, null);
    }

    /**
     * Same, with the visitor's cookies for this one call ({@code cookiesFile} is a private copy, because
     * yt-dlp rewrites the file it is given) and the operator's proxy when one is configured.
     */
    public String dumpJson(String url, boolean flat, Integer playlistEnd, boolean noPlaylist, Path cookiesFile) {
        List<String> command = new ArrayList<>(List.of(executable, "--dump-single-json", "--no-warnings",
                "--socket-timeout", "20"));
        if (flat) {
            command.add("--flat-playlist");
        }
        if (playlistEnd != null) {
            command.add("--playlist-end");
            command.add(String.valueOf(playlistEnd));
        }
        if (noPlaylist) {
            command.add("--no-playlist");
        }
        if (cookiesFile != null) {
            command.add("--cookies");
            command.add(cookiesFile.toString());
        }
        if (!proxy.isEmpty()) {
            command.add("--proxy");
            command.add(proxy);
        }
        command.add("--"); // everything after this is a URL, never an option
        command.add(url);
        try {
            ProcessRunner.Result result = ProcessRunner.run(command, timeout);
            if (result.exitCode() != 0) {
                ReasonCode reason = YtDlpErrors.classify(result.stderr());
                log.warn("yt-dlp failed ({}): {}", reason.code(), abbreviate(result.stderr()));
                throw new NextubeException(reason);
            }
            return result.stdout();
        } catch (IOException e) {
            log.error("Could not start yt-dlp at '{}'", executable, e);
            throw new NextubeException(ReasonCode.TOOL_MISSING, e);
        } catch (TimeoutException e) {
            throw new NextubeException(ReasonCode.TIMEOUT, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new NextubeException(ReasonCode.ERROR, e);
        }
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        String trimmed = text.trim();
        return trimmed.length() <= 500 ? trimmed : trimmed.substring(0, 500) + "...";
    }
}
