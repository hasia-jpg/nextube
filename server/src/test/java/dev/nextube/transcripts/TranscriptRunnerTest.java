package dev.nextube.transcripts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nextube.core.DownloadFailedException;
import dev.nextube.core.JobInterruptedException;
import dev.nextube.core.ReasonCode;
import dev.nextube.download.DownloadContext;
import dev.nextube.process.CommandExecutor;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class TranscriptRunnerTest {

    private static final String A = "AAAAAAAAAAA";
    private static final String B = "BBBBBBBBBBB";
    private static final String C = "CCCCCCCCCCC";

    private static final String VTT = "WEBVTT\n\n00:00:01.000 --> 00:00:03.000\nHello there.\n\n"
            + "00:00:03.500 --> 00:00:05.000\nGeneral Kenobi.\n";

    private static final String AUTO_VTT = String.join("\n", "WEBVTT", "",
            "00:00:00.160 --> 00:00:03.270 align:start position:0%",
            "hello<00:00:00.640><c> and</c><00:00:00.799><c> welcome</c>", "",
            "00:00:03.270 --> 00:00:03.280 align:start position:0%", "hello and welcome", "",
            "00:00:03.280 --> 00:00:05.670 align:start position:0%", "hello and welcome",
            "to the<00:00:04.000><c> course</c>", "");

    private record Reply(int exit, List<String> lines, String vtt) {
        static Reply ok(String... lines) {
            return new Reply(0, List.of(lines), null);
        }

        static Reply subs(String vtt) {
            return new Reply(0, List.of(), vtt);
        }

        static Reply fail(String line) {
            return new Reply(1, List.of(line), null);
        }
    }

    /** A pretend yt-dlp: answers the info call and the subtitle call from scripts. */
    private static final class FakeYtDlp implements CommandExecutor {
        final List<List<String>> commands = new ArrayList<>();
        final Map<String, Deque<Reply>> info = new HashMap<>();
        final Map<String, Deque<Reply>> subs = new HashMap<>();
        final Map<String, Map<?, ?>> parsed = new HashMap<>();
        Runnable afterSubs = () -> { };

        void info(String id, String title, String language, List<String> manual, List<String> auto) {
            Map<String, Object> data = new HashMap<>();
            data.put("id", id);
            data.put("title", title);
            data.put("language", language);
            Map<String, Object> m = new HashMap<>();
            manual.forEach(k -> m.put(k, List.of(Map.of("ext", "vtt"))));
            Map<String, Object> a = new HashMap<>();
            auto.forEach(k -> a.put(k, List.of(Map.of("ext", "vtt"))));
            data.put("subtitles", m);
            data.put("automatic_captions", a);
            String line = "{\"fake\":\"" + id + "\"}";
            parsed.put(line, data);
            script(info, id, Reply.ok(line));
        }

        void script(Map<String, Deque<Reply>> where, String id, Reply... replies) {
            where.put(id, new ArrayDeque<>(List.of(replies)));
        }

        long callsFor(String id, String kind) {
            return commands.stream().filter(c -> c.get(c.size() - 1).endsWith("v=" + id))
                    .filter(c -> kind.equals("info") ? c.contains("--dump-json") : !c.contains("--dump-json")).count();
        }

        @Override
        public int run(List<String> command, Consumer<String> onLine, BooleanSupplier shouldStop) throws IOException {
            commands.add(List.copyOf(command));
            if (shouldStop.getAsBoolean()) {
                throw new JobInterruptedException();
            }
            String url = command.get(command.size() - 1);
            String id = url.substring(url.indexOf("v=") + 2);
            boolean isSubs = command.contains("--write-subs") || command.contains("--write-auto-subs");
            Deque<Reply> queue = (isSubs ? subs : info).get(id);
            Reply reply = queue.size() > 1 ? queue.poll() : queue.peek();
            reply.lines().forEach(onLine);
            if (isSubs && reply.vtt() != null) {
                Path dir = Path.of(command.get(command.indexOf("-o") + 1)).getParent();
                String key = command.get(command.indexOf("--sub-langs") + 1);
                Files.writeString(dir.resolve(id + "." + key + ".vtt"), reply.vtt(), StandardCharsets.UTF_8);
            }
            if (isSubs) {
                afterSubs.run();
            }
            return reply.exit();
        }
    }

    private static final class Ctx implements DownloadContext {
        final List<String> logs = new ArrayList<>();
        volatile boolean stop;

        @Override
        public void log(String message) {
            logs.add(message);
        }

        @Override
        public void progress(double percent, String speed, String eta) {
        }

        @Override
        public boolean shouldStop() {
            return stop;
        }
    }

    private final List<Long> pauses = new ArrayList<>();

    private TranscriptRunner runner(FakeYtDlp fake) {
        return new TranscriptRunner("yt-dlp", fake, json -> fake.parsed.get(json), (ms, stop) -> pauses.add(ms));
    }

    private static TranscriptRunner.TranscriptJob job(TranscriptOptions options, String... ids) {
        List<TranscriptRunner.Video> videos = new ArrayList<>();
        for (String id : ids) {
            videos.add(new TranscriptRunner.Video(id, null));
        }
        return new TranscriptRunner.TranscriptJob("My Course", videos, options);
    }

    private static Path newJobDir() throws IOException {
        return Files.createTempDirectory("nextube-transcripts").resolve("job");
    }

    private static TranscriptOptions options(String formats, boolean combine, int retries) {
        return TranscriptOptions.of(List.of(formats.split(",")), List.of("en"), false, true, combine, 350, retries);
    }

    private static boolean has(Path jobDir, String file) {
        return Files.isRegularFile(jobDir.resolve("files").resolve(file));
    }

    @Test
    void makesEveryFormatACombinedFileAndAnIndex() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.info(A, "Video A", "en", List.of("en"), List.of());
        fake.info(B, "Video B", "en", List.of("en"), List.of());
        fake.script(fake.subs, A, Reply.subs(VTT));
        fake.script(fake.subs, B, Reply.subs(VTT));
        Path dir = newJobDir();
        Ctx ctx = new Ctx();

        TranscriptRunner.Summary s = runner(fake).run(job(options("md,srt", true, 3), A, B), ctx, dir,
                Path.of("cookies.txt"), "http://proxy:8080");

        assertEquals(2, s.transcripts());
        assertFalse(s.blocked());
        assertTrue(has(dir, "01 - Video A.md") && has(dir, "01 - Video A.srt"));
        assertTrue(has(dir, "02 - Video B.md") && has(dir, "02 - Video B.srt"));
        assertTrue(has(dir, "My Course - all transcripts.md"));
        String index = Files.readString(dir.resolve("files/index.csv"));
        assertTrue(index.contains(A + ",Video A,ok,en,4,01 - Video A.md,"), index);
        assertEquals(List.of(350L), pauses, "one pause, between the two videos");

        List<String> info = fake.commands.get(0);
        assertEquals("yt-dlp", info.get(0));
        assertTrue(info.contains("--ignore-config") && info.contains("--dump-json") && info.contains("--no-playlist"));
        assertEquals("cookies.txt", info.get(info.indexOf("--cookies") + 1));
        assertEquals("http://proxy:8080", info.get(info.indexOf("--proxy") + 1));
        assertEquals("--", info.get(info.size() - 2));
        List<String> subs = fake.commands.get(1);
        assertTrue(subs.contains("--write-subs") && !subs.contains("--write-auto-subs"));
        assertEquals("en", subs.get(subs.indexOf("--sub-langs") + 1));
        assertEquals("vtt", subs.get(subs.indexOf("--convert-subs") + 1));
        assertFalse(Files.exists(dir.resolve("captions/tmp-" + A)), "work folder is removed");
    }

    @Test
    void automaticCaptionsUseTheOriginalTrackAndLoseTheirRepeats() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.info(A, "Auto", "en", List.of(), List.of("en", "en-orig", "fr"));
        fake.script(fake.subs, A, Reply.subs(AUTO_VTT));
        Path dir = newJobDir();

        TranscriptRunner.Summary s = runner(fake).run(job(options("txt", false, 0), A), new Ctx(), dir, null, null);

        assertEquals(1, s.transcripts());
        List<String> subs = fake.commands.get(1);
        assertTrue(subs.contains("--write-auto-subs"));
        assertEquals("en-orig", subs.get(subs.indexOf("--sub-langs") + 1));
        assertFalse(subs.contains("--cookies"));
        String txt = Files.readString(dir.resolve("files/01 - Auto.txt"));
        assertTrue(txt.contains("[00:00] hello and welcome\n[00:03] to the course\n"), txt);
        assertFalse(has(dir, "My Course - all transcripts.md"), "combine was off");
    }

    @Test
    void reportsVideosWithoutCaptionsInTheRightLanguage() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.info(A, "Silent", "en", List.of(), List.of());
        fake.info(B, "French", "fr", List.of("fr", "de"), List.of());
        Path dir = newJobDir();

        TranscriptRunner.Summary s = runner(fake).run(job(options("md", false, 0), A, B), new Ctx(), dir, null, null);

        assertEquals(0, s.transcripts());
        assertEquals(TranscriptStatus.NO_TRANSCRIPT, s.entries().get(0).status());
        assertEquals("This video has no captions.", s.entries().get(0).detail());
        assertEquals("No captions in en. Available: de, fr.", s.entries().get(1).detail());
        assertEquals(0, fake.callsFor(A, "subs") + fake.callsFor(B, "subs"));
    }

    @Test
    void permanentFailuresAreNotRetried() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.script(fake.info, A, Reply.fail("ERROR: [youtube] AAAAAAAAAAA: Private video. Sign in if you've been granted access"));
        fake.script(fake.info, B, Reply.fail("ERROR: [youtube] BBBBBBBBBBB: Sign in to confirm your age. This video may be inappropriate"));
        fake.script(fake.info, C, Reply.fail("ERROR: [youtube] CCCCCCCCCCC: Video unavailable"));
        TranscriptRunner.Summary s = runner(fake).run(job(options("md", false, 3), A, B, C), new Ctx(), newJobDir(), null, null);

        assertEquals(TranscriptStatus.UNAVAILABLE, s.entries().get(0).status());
        assertEquals(TranscriptStatus.AGE_RESTRICTED, s.entries().get(1).status());
        assertEquals(TranscriptStatus.UNAVAILABLE, s.entries().get(2).status());
        assertEquals(3, fake.commands.size(), "one call each, no retries");
        assertFalse(s.blocked());
    }

    @Test
    void temporaryFailuresAreRetriedWithGrowingPauses() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.info(A, "Flaky", "en", List.of("en"), List.of());
        Deque<Reply> flaky = new ArrayDeque<>(List.of(
                Reply.fail("ERROR: unable to download webpage: HTTP Error 500"),
                Reply.fail("ERROR: unable to download webpage: HTTP Error 500"),
                fake.info.get(A).peek()));
        fake.info.put(A, flaky);
        fake.script(fake.subs, A, Reply.subs(VTT));
        Ctx ctx = new Ctx();

        TranscriptRunner.Summary s = runner(fake).run(job(options("md", false, 3), A), ctx, newJobDir(), null, null);

        assertEquals(1, s.transcripts());
        assertEquals(List.of(700L, 1400L), pauses);
        assertEquals(3, fake.callsFor(A, "info"));
        assertTrue(ctx.logs.stream().anyMatch(l -> l.contains("trying again in")));
    }

    @Test
    void aBlockStopsTheJobAndSkipsTheRest() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.info(A, "Fine", "en", List.of("en"), List.of());
        fake.script(fake.subs, A, Reply.subs(VTT));
        fake.script(fake.info, B, Reply.fail("ERROR: unable to download webpage: HTTP Error 429: Too Many Requests"));
        Path dir = newJobDir();
        Ctx ctx = new Ctx();

        TranscriptRunner.Summary s = runner(fake).run(job(options("md", true, 3), A, B, C), ctx, dir, null, null);

        assertTrue(s.blocked());
        assertEquals(1, s.transcripts());
        assertEquals(TranscriptStatus.OK, s.entries().get(0).status());
        assertEquals(TranscriptStatus.BLOCKED, s.entries().get(1).status());
        assertEquals(TranscriptStatus.SKIPPED, s.entries().get(2).status());
        assertEquals(4, fake.callsFor(B, "info"), "first try plus three retries");
        assertEquals(0, fake.callsFor(C, "info"), "nothing is asked of YouTube after the block");
        assertEquals(List.of(350L, 700L, 1400L, 2800L), pauses);
        assertTrue(has(dir, "My Course - all transcripts.md"), "what was made is kept");
        assertTrue(ctx.logs.stream().anyMatch(l -> l.contains("blocking requests")));
    }

    @Test
    void failsOnlyWhenTheBlockMeansNothingWasMade() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.script(fake.info, A, Reply.fail("ERROR: HTTP Error 429: Too Many Requests"));
        fake.script(fake.info, B, Reply.fail("never asked"));
        Path dir = newJobDir();
        DownloadFailedException e = assertThrows(DownloadFailedException.class,
                () -> runner(fake).run(job(options("md", true, 0), A, B), new Ctx(), dir, null, null));
        assertEquals(ReasonCode.BLOCKED, e.reason());
        String index = Files.readString(dir.resolve("files/index.csv"));
        assertTrue(index.contains(",blocked,") && index.contains(",skipped,"), "the index is still written");
    }

    @Test
    void aRefusedSubtitleRequestThatExitsZeroCountsAsABlock() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.info(A, "Throttled", "en", List.of("en"), List.of());
        fake.script(fake.subs, A, Reply.ok(
                "WARNING: Unable to download video subtitles for 'en': HTTP Error 429: Too Many Requests"));
        Path dir = newJobDir();
        DownloadFailedException e = assertThrows(DownloadFailedException.class,
                () -> runner(fake).run(job(options("md", false, 0), A), new Ctx(), dir, null, null));
        assertEquals(ReasonCode.BLOCKED, e.reason());
        assertTrue(Files.readString(dir.resolve("files/index.csv")).contains(",blocked,"));
        assertEquals(1, fake.callsFor(A, "subs"), "a block is not mistaken for 'no file' and retried forever");
    }

    @Test
    void aSecondRunOfTheSameJobUsesWhatWasAlreadyFetched() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.info(A, "Video A", "en", List.of("en"), List.of());
        fake.script(fake.subs, A, Reply.subs(VTT));
        Path dir = newJobDir();
        TranscriptRunner runner = runner(fake);
        runner.run(job(options("md", false, 0), A), new Ctx(), dir, null, null);
        int before = fake.commands.size();
        Files.delete(dir.resolve("files/01 - Video A.md"));

        TranscriptRunner.Summary s = runner.run(job(options("md", false, 0), A), new Ctx(), dir, null, null);

        assertEquals(before, fake.commands.size(), "no yt-dlp call the second time");
        assertEquals(TranscriptStatus.CACHED, s.entries().get(0).status());
        assertEquals(1, s.transcripts());
        assertTrue(has(dir, "01 - Video A.md"), "the file is written again");
    }

    @Test
    void stopsWhenTheJobIsCancelled() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.info(A, "A", "en", List.of("en"), List.of());
        fake.info(B, "B", "en", List.of("en"), List.of());
        fake.script(fake.subs, A, Reply.subs(VTT));
        fake.script(fake.subs, B, Reply.subs(VTT));
        Ctx ctx = new Ctx();
        fake.afterSubs = () -> ctx.stop = true;
        assertThrows(JobInterruptedException.class,
                () -> runner(fake).run(job(options("md", false, 0), A, B), ctx, newJobDir(), null, null));
        assertEquals(0, fake.callsFor(B, "info"));
    }

    @Test
    void anUnusableCaptionFileOrKeyIsReportedNotTrusted() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.info(A, "Empty", "en", List.of("en"), List.of());
        fake.script(fake.subs, A, Reply.subs("WEBVTT\n\n"));
        fake.info(B, "Evil", "en", List.of("--exec"), List.of());
        TranscriptOptions any = TranscriptOptions.of(List.of("md"), List.of("en"), true, true, false, 350, 0);

        TranscriptRunner.Summary s = runner(fake).run(job(any, A, B), new Ctx(), newJobDir(), null, null);

        assertEquals("The caption file had no text.", s.entries().get(0).detail());
        assertEquals(TranscriptStatus.NO_TRANSCRIPT, s.entries().get(1).status());
        assertEquals(0, fake.callsFor(B, "subs"), "a track key that looks like an option is never passed on");
    }

    @Test
    void badVideoIdsNeverReachYtDlp() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        TranscriptRunner.Summary s = runner(fake).run(job(options("md", false, 0), "--exec=evil", "short"),
                new Ctx(), newJobDir(), null, null);
        assertEquals(0, fake.commands.size());
        assertEquals(TranscriptStatus.ERROR, s.entries().get(0).status());
        assertEquals(TranscriptStatus.ERROR, s.entries().get(1).status());
    }

    @Test
    void aJobThatMadeNothingFailsWithAnExplanation() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.info(A, "Silent", "en", List.of(), List.of());
        fake.script(fake.info, B, Reply.fail("ERROR: [youtube] BBBBBBBBBBB: Private video"));
        TranscriptRunner.Summary s = runner(fake).run(job(options("md", true, 0), A, B), new Ctx(), newJobDir(), null, null);
        DownloadFailedException e = assertThrows(DownloadFailedException.class, s::requireTranscripts);
        assertEquals("No transcripts could be made: 1 no transcript, 1 unavailable.", e.getMessage());

        FakeYtDlp ok = new FakeYtDlp();
        ok.info(C, "Fine", "en", List.of("en"), List.of());
        ok.script(ok.subs, C, Reply.subs(VTT));
        runner(ok).run(job(options("md", false, 0), C), new Ctx(), newJobDir(), null, null).requireTranscripts();
    }

    @Test
    void theBlockMessageNamesTheRateLimitSoTheAdviceFitsIt() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.script(fake.info, A, Reply.fail("ERROR: unable to download webpage: HTTP Error 429: Too Many Requests"));
        DownloadFailedException e = assertThrows(DownloadFailedException.class,
                () -> runner(fake).run(job(options("md", false, 0), A), new Ctx(), newJobDir(), null, null));
        assertTrue(e.getMessage().contains("HTTP Error 429"), e.getMessage());
    }

    @Test
    void optionsAreClampedAndValidated() {
        TranscriptOptions o = TranscriptOptions.of(List.of("MD", "srt", "md"), List.of("en", "en", "pt-BR"), true,
                false, false, 5, 99);
        assertEquals(2, o.formats().size());
        assertEquals(List.of("en", "pt-BR"), o.languages());
        assertEquals(TranscriptOptions.MIN_DELAY_MILLIS, o.delayMillis());
        assertEquals(TranscriptOptions.MAX_RETRIES, o.retries());
        assertTrue(o.anyLanguage() && !o.timestamps() && !o.combine());
        assertEquals(TranscriptOptions.MAX_DELAY_MILLIS,
                TranscriptOptions.of(null, null, null, null, null, 999_999, -4).delayMillis());
        assertEquals(0, TranscriptOptions.of(null, null, null, null, null, null, -4).retries());
        TranscriptOptions d = TranscriptOptions.of(null, null, null, null, null, null, null);
        assertEquals(TranscriptOptions.defaults(), d);
        assertThrows(dev.nextube.core.NextubeException.class,
                () -> TranscriptOptions.of(List.of("docx"), null, null, null, null, null, null));
        assertThrows(dev.nextube.core.NextubeException.class,
                () -> TranscriptOptions.of(null, List.of("en; rm -rf"), null, null, null, null, null));
        assertThrows(dev.nextube.core.NextubeException.class,
                () -> TranscriptOptions.of(null, List.of("--exec"), null, null, null, null, null));
    }

    @Test
    void videoInfoReadsYtDlpMaps() {
        Map<String, Object> data = new HashMap<>();
        data.put("id", "x");
        data.put("title", "T");
        data.put("subtitles", Map.of("en", List.of(Map.of("ext", "vtt")), "fr", List.of(), "live_chat", List.of(Map.of())));
        data.put("automatic_captions", Map.of("en-orig", List.of(Map.of("ext", "vtt"))));
        VideoInfo info = VideoInfo.fromMap(data);
        assertEquals(List.of("en", "live_chat"), info.manualKeys().stream().sorted().toList());
        assertEquals(List.of("en-orig"), info.autoKeys());
        assertEquals(null, info.language());
        assertFalse(info.hasNoCaptions());
        assertTrue(VideoInfo.fromMap(Map.of("id", "x")).hasNoCaptions());
        assertTrue(VideoInfo.fromMap(Map.of("subtitles", Map.of("live_chat", List.of(Map.of())))).hasNoCaptions());
    }
}
