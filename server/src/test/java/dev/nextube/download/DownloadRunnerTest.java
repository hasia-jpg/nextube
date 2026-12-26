package dev.nextube.download;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nextube.core.DownloadFailedException;
import dev.nextube.core.DownloadLimits;
import dev.nextube.core.DownloadOptions;
import dev.nextube.core.JobInterruptedException;
import dev.nextube.core.NextubeException;
import dev.nextube.core.ProgressLine;
import dev.nextube.core.ReasonCode;
import dev.nextube.process.CommandExecutor;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class DownloadRunnerTest {

    private static final String PLAYLIST = "https://www.youtube.com/playlist?list=PLZPZq0r_RZOOkUQbat8LyQii36cJf2SWT";

    /** Plays back scripted passes: each pass is a list of output lines and an exit code. */
    private static class FakeExecutor implements CommandExecutor {
        final List<List<String>> commands = new ArrayList<>();
        final List<List<String>> lines = new ArrayList<>();
        final List<Integer> exits = new ArrayList<>();
        IOException failToStart;
        boolean interrupt;

        FakeExecutor pass(int exit, String... output) {
            exits.add(exit);
            lines.add(List.of(output));
            return this;
        }

        @Override
        public int run(List<String> command, Consumer<String> onLine, BooleanSupplier shouldStop)
                throws IOException {
            commands.add(command);
            if (failToStart != null) {
                throw failToStart;
            }
            if (interrupt) {
                throw new JobInterruptedException();
            }
            int i = commands.size() - 1;
            lines.get(i).forEach(onLine);
            return exits.get(i);
        }
    }

    private static final class Ctx implements DownloadContext {
        final List<String> logs = new ArrayList<>();
        final List<Double> percents = new ArrayList<>();
        final List<String> speeds = new ArrayList<>();
        boolean stop;

        @Override
        public void log(String message) {
            logs.add(message);
        }

        @Override
        public void progress(double percent, String speed, String eta) {
            percents.add(percent);
            speeds.add(speed);
        }

        @Override
        public boolean shouldStop() {
            return stop;
        }
    }

    private static DownloadJob job(String url, DownloadOptions options) {
        return new DownloadJob(url, "Python for beginners", options);
    }

    private static Path tmp() throws IOException {
        return Files.createTempDirectory("nextube-test");
    }

    @Test
    void buildsTheCommandAndReportsProgress() throws IOException {
        FakeExecutor exec = new FakeExecutor().pass(0,
                "[youtube] Extracting URL",
                "NXT|downloading|50|100|NA|1048576|10|1|2",
                "NXT|finished|100|100|NA|NA|NA|1|2");
        Ctx ctx = new Ctx();
        Path data = tmp();
        new DownloadRunner("yt-dlp", exec, () -> 0L).run(job(PLAYLIST, DownloadOptions.defaults()), ctx, data, null, null);

        List<String> cmd = exec.commands.get(0);
        assertEquals("yt-dlp", cmd.get(0));
        assertEquals("--ignore-config", cmd.get(1));
        assertTrue(cmd.contains("--yes-playlist"));
        assertTrue(cmd.contains("--newline"));
        assertEquals(ProgressLine.TEMPLATE, cmd.get(cmd.indexOf("--progress-template") + 1));
        assertEquals("--", cmd.get(cmd.size() - 2));
        assertEquals(PLAYLIST, cmd.get(cmd.size() - 1));
        // everything for this job lives in its own folder
        assertEquals(data.resolve("archive.txt").toString(), cmd.get(cmd.indexOf("--download-archive") + 1));
        assertTrue(cmd.get(cmd.indexOf("-o") + 1).startsWith(data.resolve("files").toString()));
        assertTrue(Files.isDirectory(data.resolve("files")));

        assertEquals(List.of(25.0), ctx.percents);       // only the "downloading" line, item 1 of 2 at 50 %
        assertEquals(List.of("1.0 MiB/s"), ctx.speeds);
        assertTrue(ctx.logs.contains("[youtube] Extracting URL"));
        assertTrue(ctx.logs.get(0).startsWith("[nextube] Starting playlist download"));
        assertFalse(ctx.logs.stream().anyMatch(l -> l.startsWith("NXT|")));
    }

    @Test
    void retriesTheRemainingItemsUntilAPassSucceeds() throws IOException {
        FakeExecutor exec = new FakeExecutor()
                .pass(1, "ERROR: [youtube] a: HTTP Error 429: Too Many Requests")
                .pass(1, "ERROR: [youtube] b: HTTP Error 429: Too Many Requests")
                .pass(0);
        Ctx ctx = new Ctx();
        new DownloadRunner("yt-dlp", exec, () -> 0L).run(job(PLAYLIST, DownloadOptions.defaults()), ctx, tmp(), null, null);

        assertEquals(3, exec.commands.size());
        assertTrue(ctx.logs.contains("[retry] pass 1/3 had errors; retrying the remaining items"));
        assertTrue(ctx.logs.contains("[retry] pass 2/3 had errors; retrying the remaining items"));
    }

    @Test
    void failsWithTheClassifiedReasonAfterTheLastPass() throws IOException {
        FakeExecutor exec = new FakeExecutor()
                .pass(1, "ERROR: [youtube] x: Private video. Sign in if you've been granted access")
                .pass(1, "WARNING: still failing")
                .pass(1);
        DownloadOptions options = new DownloadOptions(null, null, null, null, null, null, null, null, 3,
                null, null, null, null, null, null, null, null);
        DownloadFailedException e = assertThrows(DownloadFailedException.class,
                () -> new DownloadRunner("yt-dlp", exec, () -> 0L).run(job(PLAYLIST, options), new Ctx(), tmp(), null, null));
        assertEquals(3, exec.commands.size());
        assertEquals(ReasonCode.PRIVATE, e.reason());
        assertTrue(e.detail().contains("Private video"));
    }

    @Test
    void failsWithAGenericSentenceWhenNoErrorLineWasSeen() throws IOException {
        FakeExecutor exec = new FakeExecutor().pass(1).pass(1).pass(1);
        DownloadFailedException e = assertThrows(DownloadFailedException.class,
                () -> new DownloadRunner("yt-dlp", exec, () -> 0L).run(job(PLAYLIST, null), new Ctx(), tmp(), null, null));
        assertEquals(ReasonCode.ERROR, e.reason());
        assertEquals("Some items could not be downloaded", e.detail());
    }

    @Test
    void stopBeforeStartingRunsNothing() throws IOException {
        FakeExecutor exec = new FakeExecutor().pass(0);
        Ctx ctx = new Ctx();
        ctx.stop = true;
        assertThrows(JobInterruptedException.class,
                () -> new DownloadRunner("yt-dlp", exec, () -> 0L).run(job(PLAYLIST, null), ctx, tmp(), null, null));
        assertTrue(exec.commands.isEmpty());
    }

    @Test
    void stopDuringARunPropagatesAndIsNotRetried() throws IOException {
        FakeExecutor exec = new FakeExecutor().pass(0);
        exec.interrupt = true;
        assertThrows(JobInterruptedException.class,
                () -> new DownloadRunner("yt-dlp", exec, () -> 0L).run(job(PLAYLIST, null), new Ctx(), tmp(), null, null));
        assertEquals(1, exec.commands.size());
    }

    @Test
    void stopAfterAFailedPassEndsTheJobWithoutRetrying() throws IOException {
        Ctx ctx = new Ctx();
        FakeExecutor exec = new FakeExecutor() {
            @Override
            public int run(List<String> command, Consumer<String> onLine, BooleanSupplier shouldStop)
                    throws IOException {
                ctx.stop = true;      // the person pauses while the pass is ending with errors
                return super.run(command, onLine, shouldStop);
            }
        }.pass(1, "ERROR: boom");
        assertThrows(JobInterruptedException.class,
                () -> new DownloadRunner("yt-dlp", exec, () -> 0L).run(job(PLAYLIST, null), ctx, tmp(), null, null));
        assertEquals(1, exec.commands.size());
    }

    @Test
    void anUnsupportedLinkIsRejectedBeforeAnythingRuns() throws IOException {
        FakeExecutor exec = new FakeExecutor();
        NextubeException e = assertThrows(NextubeException.class,
                () -> new DownloadRunner("yt-dlp", exec, () -> 0L).run(job("https://example.com/x", null), new Ctx(), tmp(), null, null));
        assertEquals(ReasonCode.INVALID_URL, e.reason());
        assertTrue(exec.commands.isEmpty());
    }

    @Test
    void aMissingProgramBecomesToolMissing() throws IOException {
        FakeExecutor exec = new FakeExecutor();
        exec.failToStart = new IOException("Cannot run program \"yt-dlp\"");
        NextubeException e = assertThrows(NextubeException.class,
                () -> new DownloadRunner("yt-dlp", exec, () -> 0L).run(job(PLAYLIST, null), new Ctx(), tmp(), null, null));
        assertEquals(ReasonCode.TOOL_MISSING, e.reason());
    }

    @Test
    void progressIsThrottled() throws IOException {
        String[] lines = new String[10];
        for (int i = 0; i < lines.length; i++) {
            lines[i] = "NXT|downloading|" + (i * 10) + "|100|NA|NA|NA|NA|NA";
        }
        FakeExecutor exec = new FakeExecutor().pass(0, lines);
        Ctx ctx = new Ctx();
        long[] now = {0};
        // every line arrives 100 ms after the previous one; a report goes out at most every 250 ms
        new DownloadRunner("yt-dlp", exec, () -> now[0] += 100_000_000L).run(job(PLAYLIST, null), ctx, tmp(), null, null);
        assertEquals(List.of(0.0, 30.0, 60.0, 90.0), ctx.percents);
    }

    @Test
    void cookiesAndProxyReachTheCommand() throws IOException {
        FakeExecutor exec = new FakeExecutor().pass(0);
        Path cookies = Path.of("cookies.txt");
        new DownloadRunner("yt-dlp", exec, () -> 0L).run(job(PLAYLIST, null), new Ctx(), tmp(), cookies, "socks5://p:1");
        List<String> cmd = exec.commands.get(0);
        assertEquals(cookies.toString(), cmd.get(cmd.indexOf("--cookies") + 1));
        assertEquals("socks5://p:1", cmd.get(cmd.indexOf("--proxy") + 1));
    }

    /** Calls the line handler, then honours a stop request the way the real process does. */
    private static class StoppableExecutor extends FakeExecutor {
        @Override
        public int run(List<String> command, Consumer<String> onLine, BooleanSupplier shouldStop)
                throws IOException {
            commands.add(command);
            for (String line : lines.get(commands.size() - 1)) {
                onLine.accept(line);
                if (shouldStop.getAsBoolean()) {
                    throw new JobInterruptedException();
                }
            }
            return exits.get(commands.size() - 1);
        }
    }

    private static void fill(Path jobDir, int bytes) throws IOException {
        Path file = jobDir.resolve("files").resolve("big.bin");
        Files.createDirectories(file.getParent());
        Files.write(file, new byte[bytes]);
    }

    @Test
    void aJobThatGrowsPastItsSizeLimitIsStoppedAndFailsWithoutRetrying() throws IOException {
        StoppableExecutor exec = new StoppableExecutor();
        exec.pass(0, "[download] one", "[download] two", "[download] three");
        Path data = tmp();
        fill(data, 2000);
        Ctx ctx = new Ctx();
        DownloadLimits limits = new DownloadLimits(0, 0, 0, 1000);
        DownloadFailedException e = assertThrows(DownloadFailedException.class,
                () -> new DownloadRunner("yt-dlp", exec, limits, () -> 0L)
                        .run(job(PLAYLIST, null), ctx, data, null, null));
        assertEquals(ReasonCode.LIMIT_REACHED, e.reason());
        assertTrue(e.detail().contains("allowed size"));
        assertEquals(1, exec.commands.size());                       // not retried
        assertTrue(ctx.logs.stream().anyMatch(l -> l.startsWith("[limit]")));
        assertEquals(1, ctx.logs.stream().filter(l -> l.startsWith("[limit] This download passed")).count());
        assertFalse(ctx.logs.contains("[download] three"));          // it stopped at the first line
    }

    @Test
    void aJobUnderItsSizeLimitRunsNormally() throws IOException {
        FakeExecutor exec = new FakeExecutor().pass(0, "[download] one", "[download] two");
        Path data = tmp();
        fill(data, 500);
        Ctx ctx = new Ctx();
        new DownloadRunner("yt-dlp", exec, new DownloadLimits(0, 0, 0, 1000), () -> 0L)
                .run(job(PLAYLIST, null), ctx, data, null, null);
        assertEquals(1, exec.commands.size());
        assertFalse(ctx.logs.stream().anyMatch(l -> l.startsWith("[limit]")));
    }

    @Test
    void theSizeIsOnlyMeasuredEveryFewSeconds() throws IOException {
        long[] now = {0};
        int[] stoppedAtLine = {-1};
        Path data = tmp();
        fill(data, 100);                                             // under the limit at first
        StoppableExecutor exec = new StoppableExecutor() {
            @Override
            public int run(List<String> command, Consumer<String> onLine, BooleanSupplier shouldStop)
                    throws IOException {
                commands.add(command);
                for (int i = 0; i < 4; i++) {
                    if (i == 1) {
                        fill(data, 5000);                            // grows after the first measurement
                    }
                    if (i == 3) {
                        now[0] += 3_000_000_000L;                    // three seconds pass
                    }
                    onLine.accept("line " + i);
                    if (shouldStop.getAsBoolean()) {
                        stoppedAtLine[0] = i;
                        throw new JobInterruptedException();
                    }
                }
                return 0;
            }
        };
        assertThrows(DownloadFailedException.class, () -> new DownloadRunner("yt-dlp", exec,
                new DownloadLimits(0, 0, 0, 1000), () -> now[0]).run(job(PLAYLIST, null), new Ctx(), data, null, null));
        // lines 1 and 2 arrive within the interval, so the growth goes unnoticed until line 3
        assertEquals(3, stoppedAtLine[0]);
    }

    @Test
    void aPersonsStopWinsOverTheSizeLimit() throws IOException {
        StoppableExecutor exec = new StoppableExecutor();
        exec.pass(0, "[download] one", "[download] two");
        Path data = tmp();
        fill(data, 2000);
        Ctx ctx = new Ctx();
        ctx.stop = true;                                             // paused before it even started
        assertThrows(JobInterruptedException.class, () -> new DownloadRunner("yt-dlp", exec,
                new DownloadLimits(0, 0, 0, 1000), () -> 0L).run(job(PLAYLIST, null), ctx, data, null, null));
        assertTrue(exec.commands.isEmpty());
    }

    @Test
    void reachingTheItemLimitIsNotAFailure() throws IOException {
        FakeExecutor exec = new FakeExecutor().pass(101, "[download] item 100 of 300");
        Ctx ctx = new Ctx();
        new DownloadRunner("yt-dlp", exec, new DownloadLimits(100, 0, 0, 0), () -> 0L)
                .run(job(PLAYLIST, null), ctx, tmp(), null, null);
        assertEquals(1, exec.commands.size());                       // finished, not retried
        assertTrue(ctx.logs.stream().anyMatch(l -> l.contains("Stopped after 100 videos")));
    }

    @Test
    void exitCode101WithoutAnItemLimitIsStillAnError() throws IOException {
        FakeExecutor exec = new FakeExecutor().pass(101).pass(101).pass(101);
        assertThrows(DownloadFailedException.class, () -> new DownloadRunner("yt-dlp", exec, () -> 0L)
                .run(job(PLAYLIST, null), new Ctx(), tmp(), null, null));
        assertEquals(3, exec.commands.size());
    }

    @Test
    void theLimitsReachTheCommand() throws IOException {
        FakeExecutor exec = new FakeExecutor().pass(0);
        new DownloadRunner("yt-dlp", exec, new DownloadLimits(100, 1_000_000L, 7200, 0), () -> 0L)
                .run(job(PLAYLIST, null), new Ctx(), tmp(), null, null);
        List<String> cmd = exec.commands.get(0);
        assertEquals("100", cmd.get(cmd.indexOf("--max-downloads") + 1));
        assertEquals("1000000", cmd.get(cmd.indexOf("--max-filesize") + 1));
        assertEquals("duration <=? 7200 & !is_live", cmd.get(cmd.indexOf("--match-filters") + 1));
    }
}
