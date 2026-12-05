package dev.nextube.download;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.nextube.core.DownloadOptions;
import dev.nextube.process.StreamingProcess;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Real yt-dlp, real network. Skipped unless the environment variable NEXTUBE_LIVE is set, so
 * {@code mvn test} stays offline. In PowerShell: {@code $env:NEXTUBE_LIVE="1"; mvn test -Dtest=DownloadRunnerLiveTest}.
 * Downloads the first video of a playlist as MP3 into a temporary folder.
 */
class DownloadRunnerLiveTest {

    private static final String PLAYLIST =
            "https://www.youtube.com/playlist?list=PLZPZq0r_RZOOkUQbat8LyQii36cJf2SWT";

    @Test
    void downloadsOneVideoAsAudio() throws IOException {
        assumeTrue(System.getenv("NEXTUBE_LIVE") != null, "set NEXTUBE_LIVE=1 to run");
        Path data = Files.createTempDirectory("nextube-live");
        List<String> logs = new ArrayList<>();
        List<Double> percents = new ArrayList<>();
        DownloadContext ctx = new DownloadContext() {
            @Override
            public void log(String message) {
                logs.add(message);
                System.out.println(message);
            }

            @Override
            public void progress(double percent, String speed, String eta) {
                percents.add(percent);
                System.out.println("PROGRESS " + percent + " " + speed + " " + eta);
            }

            @Override
            public boolean shouldStop() {
                return false;
            }
        };
        DownloadOptions options = new DownloadOptions(null, true, "mp3", null, null, null, null, null, 1,
                null, null, 1, 1, null, null, null);
        new DownloadRunner("yt-dlp", new StreamingProcess())
                .run(new DownloadJob(PLAYLIST, "Live test", options), ctx, data, null, null);

        try (Stream<Path> files = Files.walk(data.resolve("library"))) {
            assertTrue(files.anyMatch(p -> p.toString().endsWith(".mp3")), "an mp3 should exist");
        }
        assertFalse(percents.isEmpty(), "progress should have been reported");
        assertTrue(Files.size(data.resolve("archive").resolve("PLZPZq0r_RZOOkUQbat8LyQii36cJf2SWT.txt")) > 0,
                "the archive should remember the video");
    }
}
