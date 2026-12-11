package dev.nextube.transcripts;

import dev.nextube.core.DownloadFailedException;
import dev.nextube.core.Formatting;
import dev.nextube.core.JobInterruptedException;
import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import dev.nextube.core.YtDlpErrors;
import dev.nextube.download.DownloadContext;
import dev.nextube.process.CommandExecutor;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Fetches the transcripts of a list of videos with yt-dlp, one video at a time, politely.
 *
 * <p>For each video: read its caption list ({@code --dump-json}), choose a track with
 * {@link LanguageChooser}, download that track as WebVTT, and turn it into the requested files. Between
 * videos it waits, and a temporary failure is retried with growing pauses. If YouTube starts refusing
 * requests it stops asking: the video that hit the block is marked {@code blocked} and every later one
 * {@code skipped}, so the job ends quickly and nobody keeps hammering a server that said no.
 *
 * <p>No Spring. Processes go through a {@link CommandExecutor} and JSON parsing through a function, so tests
 * use neither. Results are written to {@code <jobDir>/files}; raw captions are kept in
 * {@code <jobDir>/captions} so a retry of the same job does not ask YouTube again for videos already done.
 */
public final class TranscriptRunner {

    /** The longest pause between two retries of one video. */
    static final long MAX_BACKOFF_MILLIS = 30_000;

    private static final Pattern VIDEO_ID = Pattern.compile("[A-Za-z0-9_-]{11}");
    private static final Pattern TRACK_KEY = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,34}");
    private static final int KEPT_OUTPUT_LINES = 40;

    /** One video to fetch. */
    public record Video(String id, String title) {
    }

    /**
     * @param heading used for the combined markdown file (a playlist or channel name); may be null
     */
    public record TranscriptJob(String heading, List<Video> videos, TranscriptOptions options) {
    }

    /** What happened across the whole job. */
    public record Summary(List<TranscriptIndex.Entry> entries, int transcripts, boolean blocked) {

        /**
         * A job that produced no transcript at all is a failure, not a success with an empty folder. The
         * message says what happened to the videos, in words a person can act on.
         *
         * @throws DownloadFailedException when {@code transcripts} is 0
         */
        public void requireTranscripts() {
            if (transcripts > 0) {
                return;
            }
            Map<TranscriptStatus, Integer> counts = new java.util.EnumMap<>(TranscriptStatus.class);
            for (TranscriptIndex.Entry entry : entries) {
                counts.merge(entry.status(), 1, Integer::sum);
            }
            List<String> parts = new ArrayList<>();
            counts.forEach((status, n) -> parts.add(n + " " + status.code().replace('_', ' ')));
            throw new DownloadFailedException(ReasonCode.ERROR, "No transcripts could be made"
                    + (parts.isEmpty() ? "." : ": " + String.join(", ", parts) + "."));
        }
    }

    private final String ytDlpPath;
    private final CommandExecutor executor;
    private final Function<String, Map<?, ?>> jsonParser;
    private final Sleeper sleeper;

    public TranscriptRunner(String ytDlpPath, CommandExecutor executor, Function<String, Map<?, ?>> jsonParser,
                            Sleeper sleeper) {
        this.ytDlpPath = ytDlpPath;
        this.executor = executor;
        this.jsonParser = jsonParser;
        this.sleeper = sleeper;
    }

    /**
     * @param cookiesFile this job's own copy of the person's cookies, or null
     * @param proxy       proxy URL for this job, or null
     * @throws JobInterruptedException when the job was paused or cancelled
     * @throws DownloadFailedException when YouTube blocked us before a single transcript was made
     * @throws NextubeException        {@code tool_missing} when yt-dlp cannot be started
     */
    public Summary run(TranscriptJob job, DownloadContext ctx, Path jobDir, Path cookiesFile, String proxy) {
        TranscriptOptions options = job.options();
        Path filesDir = jobDir.resolve("files");
        Path captionsDir = jobDir.resolve("captions");
        try {
            Files.createDirectories(filesDir);
            Files.createDirectories(captionsDir);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create the transcript folders", e);
        }

        List<Video> videos = job.videos();
        int width = Math.max(2, String.valueOf(videos.size()).length());
        List<TranscriptIndex.Entry> entries = new ArrayList<>();
        List<Transcript> made = new ArrayList<>();
        boolean blocked = false;
        String blockedDetail = null;
        boolean needPause = false;

        for (int i = 0; i < videos.size(); i++) {
            Video video = videos.get(i);
            if (ctx.shouldStop()) {
                throw new JobInterruptedException();
            }
            ctx.progress(Math.min(99.9, i * 100.0 / videos.size()), "", "");
            String label = (i + 1) + "/" + videos.size();

            if (blocked) {
                entries.add(entry(video, TranscriptStatus.SKIPPED, null, 0, null,
                        "Not tried, because YouTube was blocking requests."));
                continue;
            }
            if (!VIDEO_ID.matcher(video.id()).matches()) {
                entries.add(entry(video, TranscriptStatus.ERROR, null, 0, null, "Not a valid video id."));
                continue;
            }
            if (needPause) {
                sleeper.sleep(options.delayMillis(), ctx::shouldStop);
            }

            Outcome outcome = fetch(video, options, captionsDir, cookiesFile, proxy, ctx);
            needPause = outcome.usedNetwork;
            if (outcome.transcript == null) {
                entries.add(entry(video, outcome.status, outcome.language, 0, null, outcome.detail));
                ctx.log("[transcripts] " + label + " " + display(video) + ": " + outcome.status.code()
                        + (outcome.detail == null ? "" : " (" + outcome.detail + ")"));
                if (outcome.status == TranscriptStatus.BLOCKED) {
                    blocked = true;
                    blockedDetail = outcome.detail;
                    ctx.log("[transcripts] YouTube is blocking requests; stopping here. Try again in a few minutes.");
                }
                continue;
            }

            Transcript transcript = outcome.transcript;
            String base = String.format(Locale.ROOT, "%0" + width + "d - %s", i + 1,
                    Formatting.safeName(transcript.title(), transcript.videoId()));
            String firstFile = null;
            for (TranscriptFormat format : orderedFormats(options)) {
                String name = base + "." + format.extension();
                write(filesDir.resolve(name),
                        TranscriptRenderer.render(transcript, format, options.timestamps()));
                if (firstFile == null) {
                    firstFile = name;
                }
            }
            made.add(transcript);
            entries.add(new TranscriptIndex.Entry(video.id(), transcript.title(), outcome.status,
                    transcript.language(), transcript.wordCount(), firstFile, null));
            ctx.log("[transcripts] " + label + " " + display(video) + ": " + outcome.status.code() + " ("
                    + transcript.language() + (transcript.autoGenerated() ? ", automatic" : "") + ", "
                    + transcript.wordCount() + " words)");
        }

        if (options.combine() && !made.isEmpty()) {
            String heading = job.heading() != null && !job.heading().isBlank() ? job.heading() : "Transcripts";
            write(filesDir.resolve(Formatting.safeName(heading, "Transcripts") + " - all transcripts.md"),
                    TranscriptRenderer.combinedMarkdown(heading, made, options.timestamps()));
        }
        write(filesDir.resolve("index.csv"), TranscriptIndex.csv(entries));
        ctx.progress(99.9, "", "");

        if (blocked && made.isEmpty()) {
            // the wording is what the job's failure advice recognises ("HTTP Error 429")
            throw new DownloadFailedException(ReasonCode.BLOCKED,
                    "YouTube refused the requests (HTTP Error 429: Too Many Requests)."
                            + (blockedDetail == null ? "" : " " + blockedDetail));
        }
        return new Summary(entries, made.size(), blocked);
    }

    // ---- one video -------------------------------------------------------------------------------------

    private record Outcome(TranscriptStatus status, Transcript transcript, String language, String detail,
                           boolean usedNetwork) {
        static Outcome failed(TranscriptStatus status, String detail, boolean usedNetwork) {
            return new Outcome(status, null, null, detail, usedNetwork);
        }
    }

    private Outcome fetch(Video video, TranscriptOptions options, Path captionsDir, Path cookiesFile, String proxy,
                          DownloadContext ctx) {
        Optional<Transcript> cached = readCache(video, captionsDir);
        if (cached.isPresent()) {
            return new Outcome(TranscriptStatus.CACHED, cached.get(), cached.get().language(), null, false);
        }

        // 1. what captions does the video have?
        Step<VideoInfo> infoStep = withRetries(options, ctx, () -> readInfo(video, cookiesFile, proxy, ctx));
        if (infoStep.value == null) {
            return Outcome.failed(statusFor(infoStep.reason), infoStep.detail, true);
        }
        VideoInfo info = infoStep.value;
        String title = firstNonBlank(info.title(), video.title(), video.id());

        Optional<LanguageChooser.Choice> choice = LanguageChooser.choose(options.languages(), options.anyLanguage(),
                info.manualKeys(), info.autoKeys(), info.language());
        if (choice.isEmpty() || !TRACK_KEY.matcher(choice.get().key()).matches()) {
            String detail = info.hasNoCaptions()
                    ? "This video has no captions."
                    : "No captions in " + String.join(", ", options.languages()) + ". Available: "
                            + available(info) + ".";
            return Outcome.failed(TranscriptStatus.NO_TRANSCRIPT, detail, true);
        }
        LanguageChooser.Choice track = choice.get();

        // 2. download that track
        Path work = captionsDir.resolve("tmp-" + video.id());
        Step<Path> fileStep = withRetries(options, ctx,
                () -> downloadTrack(video, track, work, cookiesFile, proxy, ctx));
        if (fileStep.value == null) {
            deleteTree(work);
            return Outcome.failed(statusFor(fileStep.reason), fileStep.detail, true);
        }

        String vtt;
        try {
            vtt = Files.readString(fileStep.value, StandardCharsets.UTF_8);
        } catch (IOException e) {
            deleteTree(work);
            return Outcome.failed(TranscriptStatus.ERROR, "Could not read the downloaded captions.", true);
        }
        List<Cue> cues = SubtitleParser.parse(vtt);
        if (cues.isEmpty()) {
            deleteTree(work);
            return Outcome.failed(TranscriptStatus.NO_TRANSCRIPT, "The caption file had no text.", true);
        }

        Transcript transcript = new Transcript(video.id(), title, "https://www.youtube.com/watch?v=" + video.id(),
                track.key(), track.auto(), cues);
        writeCache(video, transcript, vtt, captionsDir);
        deleteTree(work);
        return new Outcome(TranscriptStatus.OK, transcript, track.key(), null, true);
    }

    /** The outcome of one network step, after any retries. Exactly one of value or reason is set. */
    private static final class Step<T> {
        T value;
        ReasonCode reason;
        String detail;
    }

    private interface Attempt<T> {
        /** Returns the value, or throws {@link Failure}. */
        T run();
    }

    private static final class Failure extends RuntimeException {
        final ReasonCode reason;

        Failure(ReasonCode reason, String detail) {
            super(detail, null, false, false);
            this.reason = reason;
        }
    }

    /** Runs {@code attempt}, retrying temporary failures with a growing pause. Final failures end the loop. */
    private <T> Step<T> withRetries(TranscriptOptions options, DownloadContext ctx, Attempt<T> attempt) {
        Step<T> step = new Step<>();
        for (int n = 0; n <= options.retries(); n++) {
            try {
                step.value = attempt.run();
                step.reason = null;
                step.detail = null;
                return step;
            } catch (Failure f) {
                step.reason = f.reason;
                step.detail = f.getMessage();
                if (!isTemporary(f.reason) || n == options.retries()) {
                    return step;
                }
                long wait = Math.min(MAX_BACKOFF_MILLIS, options.delayMillis() * (1L << (n + 1)));
                ctx.log("[transcripts] " + f.reason.code() + "; trying again in " + Math.max(1, wait / 1000)
                        + " s (" + (n + 1) + "/" + options.retries() + ")");
                sleeper.sleep(wait, ctx::shouldStop);
            }
        }
        return step; // not reached
    }

    private static boolean isTemporary(ReasonCode reason) {
        return reason == ReasonCode.BLOCKED || reason == ReasonCode.TIMEOUT || reason == ReasonCode.ERROR;
    }

    private static TranscriptStatus statusFor(ReasonCode reason) {
        return switch (reason) {
            case BLOCKED -> TranscriptStatus.BLOCKED;
            case AGE_RESTRICTED -> TranscriptStatus.AGE_RESTRICTED;
            case PRIVATE, UNAVAILABLE, MEMBERS_ONLY -> TranscriptStatus.UNAVAILABLE;
            default -> TranscriptStatus.ERROR;
        };
    }

    // ---- yt-dlp calls ----------------------------------------------------------------------------------

    private VideoInfo readInfo(Video video, Path cookiesFile, String proxy, DownloadContext ctx) {
        List<String> command = base(cookiesFile, proxy);
        command.addAll(List.of("--dump-json", "--skip-download", "--no-playlist", "--no-warnings"));
        command.add("--");
        command.add(watchUrl(video));

        Capture capture = execute(command, ctx);
        if (capture.exit != 0) {
            throw new Failure(YtDlpErrors.classify(capture.text()), lastError(capture));
        }
        String json = capture.lines.stream().filter(l -> l.startsWith("{")).reduce((a, b) -> b).orElse(null);
        if (json == null) {
            throw new Failure(ReasonCode.ERROR, "yt-dlp did not return any information about the video.");
        }
        try {
            return VideoInfo.fromMap(jsonParser.apply(json));
        } catch (RuntimeException e) {
            throw new Failure(ReasonCode.ERROR, "Could not read yt-dlp's answer.");
        }
    }

    private Path downloadTrack(Video video, LanguageChooser.Choice track, Path work, Path cookiesFile, String proxy,
                               DownloadContext ctx) {
        deleteTree(work);
        try {
            Files.createDirectories(work);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create a work folder", e);
        }
        List<String> command = base(cookiesFile, proxy);
        command.addAll(List.of("--skip-download", "--no-playlist", track.auto() ? "--write-auto-subs" : "--write-subs",
                "--sub-langs", track.key(), "--sub-format", "vtt/best", "--convert-subs", "vtt",
                "-o", work.resolve("%(id)s.%(ext)s").toString()));
        command.add("--");
        command.add(watchUrl(video));

        Capture capture = execute(command, ctx);
        if (capture.exit != 0) {
            throw new Failure(YtDlpErrors.classify(capture.text()), lastError(capture));
        }
        Optional<Path> file = findVtt(work, video.id());
        if (file.isPresent()) {
            return file.get();
        }
        // yt-dlp reports a refused subtitle request as a warning and still exits 0
        ReasonCode reason = YtDlpErrors.classify(capture.text());
        if (reason == ReasonCode.BLOCKED) {
            throw new Failure(ReasonCode.BLOCKED, lastError(capture));
        }
        throw new Failure(ReasonCode.ERROR, "yt-dlp did not write a caption file.");
    }

    private static Optional<Path> findVtt(Path dir, String id) {
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(p -> {
                String name = p.getFileName().toString();
                return name.startsWith(id + ".") && name.endsWith(".vtt");
            }).sorted().findFirst();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private List<String> base(Path cookiesFile, String proxy) {
        List<String> command = new ArrayList<>();
        command.add(ytDlpPath);
        command.add("--ignore-config");
        command.add("--socket-timeout");
        command.add("20");
        if (cookiesFile != null) {
            command.add("--cookies");
            command.add(cookiesFile.toString());
        }
        if (proxy != null && !proxy.isBlank()) {
            command.add("--proxy");
            command.add(proxy);
        }
        return command;
    }

    private static String watchUrl(Video video) {
        return "https://www.youtube.com/watch?v=" + video.id();
    }

    private record Capture(int exit, List<String> lines) {
        String text() {
            return String.join("\n", lines);
        }
    }

    private Capture execute(List<String> command, DownloadContext ctx) {
        Deque<String> lines = new ArrayDeque<>();
        int exit;
        try {
            exit = executor.run(command, line -> {
                if (lines.size() >= KEPT_OUTPUT_LINES && !line.startsWith("{")) {
                    lines.removeFirst();
                }
                lines.addLast(line);
            }, ctx::shouldStop);
        } catch (IOException e) {
            throw new NextubeException(ReasonCode.TOOL_MISSING, e);
        }
        return new Capture(exit, new ArrayList<>(lines));
    }

    /** The last line that looks like an error, or a plain sentence when there is none. */
    private static String lastError(Capture capture) {
        for (int i = capture.lines.size() - 1; i >= 0; i--) {
            String line = capture.lines.get(i).strip();
            if (line.startsWith("ERROR") || line.startsWith("WARNING")) {
                return line.length() <= 300 ? line : line.substring(0, 300) + "...";
            }
        }
        return "yt-dlp failed.";
    }

    // ---- files -----------------------------------------------------------------------------------------

    private static List<TranscriptFormat> orderedFormats(TranscriptOptions options) {
        return options.formats().stream().sorted(Comparator.comparing(Enum::ordinal)).toList();
    }

    private static void write(Path file, String content) {
        try {
            Files.writeString(file, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write " + file.getFileName(), e);
        }
    }

    /** Raw captions plus three lines of facts (title, track key, automatic?) so a retry needs no network. */
    private void writeCache(Video video, Transcript transcript, String vtt, Path captionsDir) {
        write(captionsDir.resolve(video.id() + ".vtt"), vtt);
        write(captionsDir.resolve(video.id() + ".meta"),
                oneLine(transcript.title()) + "\n" + transcript.language() + "\n" + transcript.autoGenerated() + "\n");
    }

    private Optional<Transcript> readCache(Video video, Path captionsDir) {
        Path vttFile = captionsDir.resolve(video.id() + ".vtt");
        Path metaFile = captionsDir.resolve(video.id() + ".meta");
        if (!Files.isRegularFile(vttFile) || !Files.isRegularFile(metaFile)) {
            return Optional.empty();
        }
        try {
            List<String> meta = Files.readAllLines(metaFile, StandardCharsets.UTF_8);
            if (meta.size() < 3) {
                return Optional.empty();
            }
            List<Cue> cues = SubtitleParser.parse(Files.readString(vttFile, StandardCharsets.UTF_8));
            if (cues.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(new Transcript(video.id(), meta.get(0), "https://www.youtube.com/watch?v=" + video.id(),
                    meta.get(1), Boolean.parseBoolean(meta.get(2)), cues));
        } catch (IOException | RuntimeException e) {
            return Optional.empty(); // a damaged cache is simply fetched again
        }
    }

    private static void deleteTree(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // the job folder is deleted as a whole later
                }
            });
        } catch (IOException ignored) {
            // same
        }
    }

    // ---- small helpers ---------------------------------------------------------------------------------

    private static TranscriptIndex.Entry entry(Video video, TranscriptStatus status, String language, int words,
                                               String file, String detail) {
        return new TranscriptIndex.Entry(video.id(), firstNonBlank(video.title(), video.id()), status, language,
                words, file, detail);
    }

    private static String display(Video video) {
        return firstNonBlank(video.title(), video.id());
    }

    private static String available(VideoInfo info) {
        List<String> all = new ArrayList<>(info.manualKeys());
        for (String key : info.autoKeys()) {
            if (key.endsWith("-orig")) {
                all.add(key.substring(0, key.length() - 5) + " (automatic)");
            }
        }
        all.remove("live_chat");
        return all.isEmpty() ? "none" : String.join(", ", all.subList(0, Math.min(all.size(), 12)));
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private static String oneLine(String text) {
        return text == null ? "" : text.replaceAll("\\s+", " ").strip();
    }
}
