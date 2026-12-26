package dev.nextube.convert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nextube.core.DownloadFailedException;
import dev.nextube.core.JobInterruptedException;
import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import dev.nextube.download.DownloadContext;
import dev.nextube.process.CommandExecutor;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class ConvertTest {

    // ---- options and formats ---------------------------------------------------------------------------

    @Test
    void formatsParseByName() {
        assertEquals(ConvertFormat.WEBM, ConvertFormat.parse(" WebM ").orElseThrow());
        assertEquals(ConvertFormat.MP3, ConvertFormat.parse("mp3").orElseThrow());
        assertTrue(ConvertFormat.parse("flac").isEmpty());
        assertTrue(ConvertFormat.parse(null).isEmpty());
        assertTrue(ConvertFormat.M4A.audioOnly() && !ConvertFormat.MP4.audioOnly());
    }

    @Test
    void optionsDefaultSnapAndValidate() {
        assertEquals(ConvertOptions.defaults(), ConvertOptions.of(null, null, null));
        assertEquals(128, ConvertOptions.of("mp3", 130, null).audioKbps());
        assertEquals(320, ConvertOptions.of("mp3", 9999, null).audioKbps());
        assertEquals(96, ConvertOptions.of("mp3", -5, null).audioKbps());
        assertEquals("high", ConvertOptions.of("mp4", null, " HIGH ").videoQuality());
        assertEquals("Convert · MP3 192k", ConvertOptions.defaults().label());
        assertEquals("Convert · MP4 compact", ConvertOptions.of("mp4", null, "compact").label());
        assertThrows(NextubeException.class, () -> ConvertOptions.of("avi", null, null));
        assertThrows(NextubeException.class, () -> ConvertOptions.of("mp4", null, "ultra"));
    }

    // ---- ffmpeg arguments ------------------------------------------------------------------------------

    private static final String[] HEAD = {"ffmpeg", "-hide_banner", "-nostdin", "-y", "-loglevel", "info",
            "-progress", "pipe:1", "-nostats", "-protocol_whitelist", "file", "-format_whitelist",
            FfmpegArgs.SAFE_INPUT.get(3), "-i", Path.of("/in/a.mp4").toString(), "-sn", "-dn"};

    private static List<String> expected(String... tail) {
        List<String> all = new ArrayList<>(List.of(HEAD));
        all.addAll(List.of(tail));
        return all;
    }

    @Test
    void ffmpegArgumentsPerFormat() {
        Path in = Path.of("/in/a.mp4");
        assertEquals(expected("-vn", "-c:a", "libmp3lame", "-b:a", "192k", Path.of("/out/a.mp3").toString()),
                FfmpegArgs.build("ffmpeg", ConvertOptions.of("mp3", 192, null), in, Path.of("/out/a.mp3")));
        assertEquals(expected("-vn", "-c:a", "aac", "-b:a", "256k", "-movflags", "+faststart", Path.of("/out/a.m4a").toString()),
                FfmpegArgs.build("ffmpeg", ConvertOptions.of("m4a", 256, null), in, Path.of("/out/a.m4a")));
        assertEquals(expected("-map", "0:v:0", "-map", "0:a:0?", "-c:v", "libx264", "-preset", "medium", "-crf", "20",
                        "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", Path.of("/out/a.mp4").toString()),
                FfmpegArgs.build("ffmpeg", ConvertOptions.of("mp4", null, "high"), in, Path.of("/out/a.mp4")));
        assertEquals(expected("-map", "0:v:0", "-map", "0:a:0?", "-c:v", "libvpx-vp9", "-b:v", "0", "-crf", "38",
                        "-row-mt", "1", "-c:a", "libopus", "-b:a", "128k", Path.of("/out/a.webm").toString()),
                FfmpegArgs.build("ffmpeg", ConvertOptions.of("webm", 128, "compact"), in, Path.of("/out/a.webm")));
    }

    @Test
    void inputAndOutputComeAfterTheirFlagsSoTheyAreNeverOptions() {
        List<String> cmd = FfmpegArgs.build("ffmpeg", ConvertOptions.defaults(), Path.of("/in/-weird name.mp4"),
                Path.of("/out/-weird name.mp3"));
        assertEquals(Path.of("/in/-weird name.mp4").toString(), cmd.get(cmd.indexOf("-i") + 1));
        assertEquals(Path.of("/out/-weird name.mp3").toString(), cmd.get(cmd.size() - 1));
    }

    // ---- progress --------------------------------------------------------------------------------------

    @Test
    void progressNeedsTheDurationThenFollowsOutTime() {
        FfmpegProgress p = new FfmpegProgress();
        assertEquals(OptionalDouble.empty(), p.feed("out_time_us=5000000"), "no duration yet");
        assertEquals(OptionalDouble.empty(), p.feed("  Duration: 00:01:40.50, start: 0.000000, bitrate: 1200 kb/s"));
        assertEquals(50.0, p.feed("out_time_us=50250000").getAsDouble(), 0.01);
        assertEquals(OptionalDouble.empty(), p.feed("speed=3.20x"));
        assertEquals("3.20x", p.speed());
        assertEquals(99.9, p.feed("out_time_us=999000000").getAsDouble(), 0.001, "never 100 until ffmpeg says end");
        assertEquals(100.0, p.feed("progress=end").getAsDouble(), 0.001);
        assertEquals(OptionalDouble.empty(), p.feed("frame=12"));
        assertEquals(OptionalDouble.empty(), new FfmpegProgress().feed("  Duration: N/A, start: 0"));
    }

    // ---- runner ----------------------------------------------------------------------------------------

    private static final class Ctx implements DownloadContext {
        final List<String> logs = new ArrayList<>();
        final List<Double> percents = new ArrayList<>();
        volatile boolean stop;

        @Override
        public void log(String message) {
            logs.add(message);
        }

        @Override
        public void progress(double percent, String speed, String eta) {
            percents.add(percent);
        }

        @Override
        public boolean shouldStop() {
            return stop;
        }
    }

    /** A pretend ffmpeg: the behaviour depends on the input file's name. */
    private static final class FakeFfmpeg implements CommandExecutor {
        final List<List<String>> commands = new ArrayList<>();
        boolean missing;
        Runnable duringRun = () -> { };

        @Override
        public int run(List<String> command, Consumer<String> onLine, BooleanSupplier shouldStop) throws IOException {
            commands.add(List.copyOf(command));
            if (missing) {
                throw new IOException("ffmpeg: not found");
            }
            Path in = Path.of(command.get(command.indexOf("-i") + 1));
            Path out = Path.of(command.get(command.size() - 1));
            String name = in.getFileName().toString();
            duringRun.run();
            if (shouldStop.getAsBoolean()) {
                Files.writeString(out, "partial");
                throw new JobInterruptedException();
            }
            if (name.startsWith("silent")) {
                onLine.accept("Output file #0 does not contain any stream");
                return 234;
            }
            if (name.startsWith("broken")) {
                onLine.accept(in + ": Invalid data found when processing input");
                return 183;
            }
            if (name.startsWith("empty")) {
                Files.writeString(out, "");
                return 0;
            }
            onLine.accept("  Duration: 00:00:10.00, start: 0.000000, bitrate: 100 kb/s");
            onLine.accept("out_time_us=5000000");
            onLine.accept("speed=2.0x");
            onLine.accept("progress=end");
            Files.writeString(out, "converted:" + name);
            return 0;
        }
    }

    private static Path newJobDir() throws IOException {
        return Files.createTempDirectory("nextube-convert").resolve("job");
    }

    private static Path source(Path dir, String name) throws IOException {
        Files.createDirectories(dir);
        Path file = dir.resolve(name);
        Files.writeString(file, "media");
        return file;
    }

    private static ConvertRunner.ConvertJob job(ConvertOptions options, Path... files) {
        List<ConvertRunner.Input> inputs = new ArrayList<>();
        for (Path file : files) {
            inputs.add(new ConvertRunner.Input(file, file.getFileName().toString()));
        }
        return new ConvertRunner.ConvertJob("Course", inputs, options);
    }

    @Test
    void convertsEveryFileAndReportsOverallProgress() throws IOException {
        Path src = Files.createTempDirectory("nextube-src");
        Path a = source(src, "Lecture 1.mp4");
        Path b = source(src, "Lecture 2.webm");
        Path dir = newJobDir();
        FakeFfmpeg fake = new FakeFfmpeg();
        Ctx ctx = new Ctx();

        ConvertRunner.Summary s = new ConvertRunner("ffmpeg", fake).run(job(ConvertOptions.defaults(), a, b), ctx, dir);

        assertEquals(2, s.converted());
        assertTrue(s.problems().isEmpty());
        assertEquals("converted:Lecture 1.mp4", Files.readString(dir.resolve("files/Lecture 1.mp3")));
        assertTrue(Files.exists(dir.resolve("files/Lecture 2.mp3")));
        assertEquals(a.toString(), fake.commands.get(0).get(fake.commands.get(0).indexOf("-i") + 1));
        assertTrue(ctx.percents.stream().anyMatch(p -> p > 24 && p < 26), "halfway through the first of two: " + ctx.percents);
        assertTrue(ctx.logs.stream().anyMatch(l -> l.contains("1/2 Lecture 1.mp4 -> Lecture 1.mp3")), ctx.logs.toString());
        s.requireConverted();
    }

    @Test
    void nameCollisionsGetANumberAndUnsafeNamesAreCleaned() throws IOException {
        Path src = Files.createTempDirectory("nextube-src");
        Path a = source(src, "talk.mp4");
        Path b = source(Files.createDirectories(src.resolve("other")), "talk.mkv");
        Path dir = newJobDir();
        new ConvertRunner("ffmpeg", new FakeFfmpeg()).run(job(ConvertOptions.defaults(), a, b), new Ctx(), dir);
        assertTrue(Files.exists(dir.resolve("files/talk.mp3")));
        assertTrue(Files.exists(dir.resolve("files/talk (2).mp3")));
        assertEquals("ab.mp3", ConvertRunner.uniqueOutput(dir.resolve("files"), "a:b?.mp4", ConvertFormat.MP3)
                .getFileName().toString());
    }

    @Test
    void aFileThatFailsIsReportedAndTheRestCarryOn() throws IOException {
        Path src = Files.createTempDirectory("nextube-src");
        Path ok = source(src, "good.mp4");
        Path silent = source(src, "silent.mp4");
        Path broken = source(src, "broken.mp4");
        Path empty = source(src, "empty.mp4");
        Path gone = src.resolve("gone.mp4");
        Path dir = newJobDir();

        ConvertRunner.Summary s = new ConvertRunner("ffmpeg", new FakeFfmpeg())
                .run(job(ConvertOptions.defaults(), silent, broken, empty, gone, ok), new Ctx(), dir);

        assertEquals(1, s.converted());
        assertEquals(List.of(
                "silent.mp4: this file has no sound to extract.",
                "broken.mp4: the file is damaged or is not a media file.",
                "empty.mp4: ffmpeg could not convert this file.",
                "gone.mp4: the file is no longer available."), s.problems());
        assertFalse(Files.exists(dir.resolve("files/silent.mp3")), "failed outputs are removed");
        assertFalse(Files.exists(dir.resolve("files/empty.mp3")));
        assertTrue(Files.exists(dir.resolve("files/good.mp3")));
    }

    @Test
    void aJobThatConvertedNothingFailsWithTheReasons() throws IOException {
        Path src = Files.createTempDirectory("nextube-src");
        ConvertRunner.Summary s = new ConvertRunner("ffmpeg", new FakeFfmpeg())
                .run(job(ConvertOptions.defaults(), source(src, "silent.mp4")), new Ctx(), newJobDir());
        DownloadFailedException e = assertThrows(DownloadFailedException.class, s::requireConverted);
        assertEquals("Nothing could be converted: silent.mp4: this file has no sound to extract.", e.getMessage());
    }

    @Test
    void videoTargetsExplainAMissingVideoDifferently() {
        assertEquals("this file has no video to convert.",
                ConvertRunner.explain(List.of("Output file #0 does not contain any stream"), false));
        assertEquals("the server ran out of disk space.", ConvertRunner.explain(List.of("No space left on device"), true));
        assertEquals("Unknown encoder 'libvpx-vp9'", ConvertRunner.explain(List.of("Unknown encoder 'libvpx-vp9'"), false));
    }

    @Test
    void cancellingRemovesTheUnfinishedFile() throws IOException {
        Path src = Files.createTempDirectory("nextube-src");
        Path a = source(src, "long.mp4");
        Path dir = newJobDir();
        Ctx ctx = new Ctx();
        FakeFfmpeg fake = new FakeFfmpeg();
        fake.duringRun = () -> ctx.stop = true;
        ctx.stop = false;
        assertThrows(JobInterruptedException.class,
                () -> new ConvertRunner("ffmpeg", fake).run(job(ConvertOptions.defaults(), a), ctx, dir));
        assertFalse(Files.exists(dir.resolve("files/long.mp3")), "the partial file is deleted");
    }

    @Test
    void aRetryKeepsTheFilesAlreadyConvertedInsteadOfMakingNumberedCopies() throws IOException {
        Path src = Files.createTempDirectory("nextube-src");
        Path a = source(src, "Lecture 1.mp4");
        Path b = source(src, "Lecture 2.mp4");
        Path c = source(src, "Lecture 3.mp4");
        Path dir = newJobDir();
        Ctx first = new Ctx();
        FakeFfmpeg interrupted = new FakeFfmpeg();
        // the visitor cancels while the second file is converting
        interrupted.duringRun = () -> {
            if (interrupted.commands.size() == 2) {
                first.stop = true;
            }
        };
        ConvertRunner.ConvertJob firstJob = job(ConvertOptions.defaults(), a, b, c);
        assertThrows(JobInterruptedException.class, () -> new ConvertRunner("ffmpeg", interrupted).run(firstJob, first, dir));
        assertTrue(Files.exists(dir.resolve("files/Lecture 1.mp3")));
        assertFalse(Files.exists(dir.resolve("files/Lecture 2.mp3")), "the unfinished file was removed");

        FakeFfmpeg second = new FakeFfmpeg();
        Ctx ctx = new Ctx();
        ConvertRunner.Summary s = new ConvertRunner("ffmpeg", second).run(job(ConvertOptions.defaults(), a, b, c), ctx, dir);

        assertEquals(3, s.converted());
        assertEquals(2, second.commands.size(), "only the two that were not finished are converted again");
        try (var files = Files.list(dir.resolve("files"))) {
            assertEquals(List.of("Lecture 1.mp3", "Lecture 2.mp3", "Lecture 3.mp3"),
                    files.map(f -> f.getFileName().toString()).sorted().toList());
        }
        assertTrue(ctx.logs.stream().anyMatch(l -> l.contains("1/3 Lecture 1.mp4: already converted")), ctx.logs.toString());
    }

    @Test
    void aRetryWithDifferentSettingsConvertsAgainAndAFileThatWasDeletedIsRedone() throws IOException {
        Path src = Files.createTempDirectory("nextube-src");
        Path a = source(src, "talk.mp4");
        Path dir = newJobDir();
        new ConvertRunner("ffmpeg", new FakeFfmpeg()).run(job(ConvertOptions.defaults(), a), new Ctx(), dir);

        FakeFfmpeg other = new FakeFfmpeg();
        new ConvertRunner("ffmpeg", other).run(
                job(new ConvertOptions(ConvertFormat.MP3, 320, "balanced"), a), new Ctx(), dir);
        assertEquals(1, other.commands.size(), "other settings are a different conversion");
        assertTrue(Files.exists(dir.resolve("files/talk (2).mp3")));

        Files.delete(dir.resolve("files/talk.mp3"));
        FakeFfmpeg again = new FakeFfmpeg();
        new ConvertRunner("ffmpeg", again).run(job(ConvertOptions.defaults(), a), new Ctx(), dir);
        assertEquals(1, again.commands.size(), "its output is gone, so it is converted again");
    }

    @Test
    void theNoteOfFinishedFilesIsKeptOutOfTheDownloadFolderAndSurvivesDamage() throws IOException {
        Path src = Files.createTempDirectory("nextube-src");
        Path a = source(src, "talk.mp4");
        Path dir = newJobDir();
        new ConvertRunner("ffmpeg", new FakeFfmpeg()).run(job(ConvertOptions.defaults(), a), new Ctx(), dir);
        assertTrue(Files.exists(dir.resolve(ConvertRunner.DONE_FILE)));
        assertFalse(Files.exists(dir.resolve("files").resolve(ConvertRunner.DONE_FILE)));

        Files.writeString(dir.resolve(ConvertRunner.DONE_FILE), "garbage without a tab\n\t\nkey\t\n");
        assertTrue(ConvertRunner.readDone(dir.resolve(ConvertRunner.DONE_FILE)).isEmpty());
        FakeFfmpeg fake = new FakeFfmpeg();
        assertEquals(1, new ConvertRunner("ffmpeg", fake).run(job(ConvertOptions.defaults(), a), new Ctx(), dir).converted());
        assertEquals(1, fake.commands.size(), "a damaged note means convert again, never a crash");
    }

    @Test
    void aStopBeforeTheFirstFileRunsNothing() throws IOException {
        Path src = Files.createTempDirectory("nextube-src");
        Ctx ctx = new Ctx();
        ctx.stop = true;
        FakeFfmpeg fake = new FakeFfmpeg();
        assertThrows(JobInterruptedException.class, () -> new ConvertRunner("ffmpeg", fake)
                .run(job(ConvertOptions.defaults(), source(src, "a.mp4")), ctx, newJobDir()));
        assertEquals(0, fake.commands.size());
    }

    @Test
    void missingFfmpegIsAToolError() throws IOException {
        Path src = Files.createTempDirectory("nextube-src");
        FakeFfmpeg fake = new FakeFfmpeg();
        fake.missing = true;
        NextubeException e = assertThrows(NextubeException.class, () -> new ConvertRunner("ffmpeg", fake)
                .run(job(ConvertOptions.defaults(), source(src, "a.mp4")), new Ctx(), newJobDir()));
        assertEquals(ReasonCode.TOOL_MISSING, e.reason());
    }
}
