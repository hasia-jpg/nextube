package dev.nextube.code;

import dev.nextube.core.DownloadFailedException;
import dev.nextube.core.DownloadLimits;
import dev.nextube.core.Formatting;
import dev.nextube.core.JobInterruptedException;
import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import dev.nextube.core.YtDlpErrors;
import dev.nextube.download.DownloadContext;
import dev.nextube.download.Retries;
import dev.nextube.download.Retries.Failure;
import dev.nextube.download.Sleeper;
import dev.nextube.process.CommandExecutor;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.DoubleConsumer;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.springframework.util.FileSystemUtils;

/**
 * Collects the code and GitHub links that the authors of a list of videos shared.
 *
 * <p>One yt-dlp call per video ({@code --dump-json}, with {@code --write-comments} when comments are to be
 * searched) gives the description, the pinned comment and the uploader's comments. {@link CodeExtractor}
 * finds the code; this class writes it to {@code <job>/files/NN_Title/}: the code file or files, or
 * {@code description.txt} when there is no code, plus {@code github_links.txt} when links were found, and
 * one {@code index.csv} for the whole job. When asked to, it also looks for code in the picture of a video whose text
 * has none ({@link ScreenReader}).
 *
 * <p>Pacing, retries and blocks work as in {@code TranscriptRunner}: a pause between videos, temporary
 * failures retried with growing pauses, and after a block no more requests are made.
 */
public final class CodeRunner {

    private static final Pattern VIDEO_ID = Pattern.compile("[A-Za-z0-9_-]{11}");
    private static final int KEPT_OUTPUT_LINES = 40;
    /** yt-dlp's comment limits: at most 50 comments, all top-level, no replies. Sorted by top, so pinned first. */
    private static final String COMMENT_ARGS = "youtube:max_comments=50,all,0,0;comment_sort=top";

    static final String SCREEN_FILE = "on_screen_code.txt";

    public record Video(String id, String title) {
    }

    /** @param heading the playlist or channel name, used in messages only; may be null */
    public record CodeJob(String heading, List<Video> videos, CodeOptions options) {
    }

    public record Summary(List<CodeIndex.Entry> entries, int videosWithFiles, boolean blocked) {

        /**
         * A job that saved nothing for any video fails, with a message that says what happened to them.
         *
         * @throws DownloadFailedException when no video produced a file
         */
        public void requireFiles() {
            if (videosWithFiles > 0) {
                return;
            }
            Map<CodeStatus, Integer> counts = new EnumMap<>(CodeStatus.class);
            for (CodeIndex.Entry entry : entries) {
                counts.merge(entry.status(), 1, Integer::sum);
            }
            List<String> parts = new ArrayList<>();
            counts.forEach((status, n) -> parts.add(n + " " + status.code().replace('_', ' ')));
            throw new DownloadFailedException(ReasonCode.ERROR, "Nothing could be saved"
                    + (parts.isEmpty() ? "." : ": " + String.join(", ", parts) + "."));
        }
    }

    private final String ytDlpPath;
    private final CommandExecutor executor;
    private final Function<String, Map<?, ?>> jsonParser;
    private final Sleeper sleeper;
    private final RepoFetcher repoFetcher;
    private final ScreenReader screenReader;
    private final DownloadLimits limits;

    public CodeRunner(String ytDlpPath, CommandExecutor executor, Function<String, Map<?, ?>> jsonParser,
                      Sleeper sleeper, ScreenReader screenReader, DownloadLimits limits) {
        this(ytDlpPath, executor, jsonParser, sleeper, new GitHubZipFetcher(), screenReader, limits);
    }

    CodeRunner(String ytDlpPath, CommandExecutor executor, Function<String, Map<?, ?>> jsonParser,
               Sleeper sleeper, RepoFetcher repoFetcher, ScreenReader screenReader, DownloadLimits limits) {
        this.screenReader = screenReader;
        this.limits = limits;
        this.repoFetcher = repoFetcher;
        this.ytDlpPath = ytDlpPath;
        this.executor = executor;
        this.jsonParser = jsonParser;
        this.sleeper = sleeper;
    }

    /**
     * @param cookiesFile this job's own copy of the person's cookies, or null
     * @param proxy       proxy URL for this job, or null
     * @throws JobInterruptedException when the job was paused or cancelled
     * @throws DownloadFailedException when YouTube blocked us before anything could be saved
     * @throws NextubeException        {@code tool_missing} when yt-dlp cannot be started
     */
    public Summary run(CodeJob job, DownloadContext ctx, Path jobDir, Path cookiesFile, String proxy) {
        CodeOptions options = job.options();
        Path filesDir = jobDir.resolve("files");
        try {
            Files.createDirectories(filesDir);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create the files folder", e);
        }

        List<Video> videos = job.videos();
        int width = Math.max(2, String.valueOf(videos.size()).length());
        List<CodeIndex.Entry> entries = new ArrayList<>();
        int withFiles = 0;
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
                entries.add(failed(video, CodeStatus.SKIPPED, "Not tried, because YouTube was blocking requests."));
                continue;
            }
            if (!VIDEO_ID.matcher(video.id()).matches()) {
                entries.add(failed(video, CodeStatus.ERROR, "Not a valid video id."));
                continue;
            }
            if (needPause) {
                sleeper.sleep(options.delayMillis(), ctx::shouldStop);
            }

            Retries.Outcome<VideoSource> step = withRetries(options, ctx, () -> read(video, options, cookiesFile, proxy, ctx));
            needPause = true;
            if (step.value == null) {
                CodeStatus status = statusFor(step.reason);
                entries.add(failed(video, status, step.detail));
                ctx.log("[code] " + label + " " + display(video) + ": " + status.code() + " (" + step.detail + ")");
                if (status == CodeStatus.BLOCKED) {
                    blocked = true;
                    blockedDetail = step.detail;
                    ctx.log("[code] YouTube is blocking requests; stopping here. Try again in a few minutes.");
                }
                continue;
            }

            VideoSource source = step.value;
            String title = firstNonBlank(source.title(), video.title(), video.id());
            CodeExtractor.VideoCode found = CodeExtractor.extract(source.description(), source.pinnedComment(),
                    source.uploaderComments(), options.extractorOptions());
            String folder = String.format(Locale.ROOT, "%0" + width + "d_%s", i + 1, Formatting.safeName(title, video.id()));

            List<ScreenReader.Shot> onScreen = List.of();
            String note = "No code found";
            if (options.readScreen() && found.extraction() == null) {
                double done = i;
                try {
                    ctx.log("[code] " + label + " " + title + ": no code in the text; downloading the video to read its picture (Beta). This can take minutes.");
                    onScreen = readScreen(video, source.durationSeconds(), options, jobDir.resolve("screen"), cookiesFile,
                            proxy, ctx, p -> ctx.progress(Math.min(99.9, (done + p) * 100.0 / videos.size()), "", ""));
                    note = "No code found, not in the picture either";
                } catch (NextubeException | Failure e) {
                    // the description is still worth saving
                    note = "No code found in the text; the picture could not be read (" + e.getMessage() + ")";
                    ctx.log("[code] " + label + " " + title + ": the picture could not be read (" + e.getMessage() + ")");
                }
            }

            CodeIndex.Entry entry;
            if (found.extraction() != null) {
                CodeExtractor.Extraction e = found.extraction();
                Map<String, String> files = e.files();
                files.forEach((name, text) -> write(filesDir.resolve(folder), name, text));
                entry = new CodeIndex.Entry(video.id(), title, CodeStatus.CODE_FOUND, e.source().label(),
                        e.language().label(), folder + "/" + e.fileName(), found.githubRepos(),
                        files.size() == 1 ? null : files.size() + " files: one per Java class.");
            } else if (!onScreen.isEmpty()) {
                write(filesDir.resolve(folder), SCREEN_FILE, screenFile(title, video.id(), onScreen));
                if (found.descriptionFallback() != null) {
                    write(filesDir.resolve(folder), "description.txt", found.descriptionFallback());
                }
                entry = new CodeIndex.Entry(video.id(), title, CodeStatus.CODE_FOUND, CodeSource.SCREEN.label(),
                        language(onScreen, options), folder + "/" + SCREEN_FILE, found.githubRepos(),
                        "Read from the picture, so expect mistakes. Check it before you use it.");
            } else if (found.descriptionFallback() != null) {
                write(filesDir.resolve(folder), "description.txt", found.descriptionFallback());
                entry = new CodeIndex.Entry(video.id(), title, CodeStatus.DESCRIPTION_ONLY, null, null,
                        folder + "/description.txt", found.githubRepos(), note + "; the description was saved.");
            } else {
                entry = new CodeIndex.Entry(video.id(), title, CodeStatus.NOTHING_FOUND, null, null, null,
                        found.githubRepos(), options.readScreen() ? note + "; no description." : "No code and no description.");
            }
            if (!found.githubRepos().isEmpty()) {
                write(filesDir.resolve(folder), "github_links.txt", String.join("\n", found.githubRepos()) + "\n");
            }
            if (entry.status().madeFiles() || !found.githubRepos().isEmpty()) {
                withFiles++;
            }
            entries.add(entry);
            ctx.log("[code] " + label + " " + title + ": " + entry.status().code()
                    + (entry.source() == null ? "" : " (" + entry.language() + ", from " + entry.source() + ")")
                    + (found.githubRepos().isEmpty() ? "" : ", " + found.githubRepos().size() + " GitHub link(s)"));
        }

        write(filesDir, "index.csv", CodeIndex.csv(entries));
        if (options.downloadRepos()) {
            RepoDownloads.fetchAll(entries, filesDir, repoFetcher, ctx);
        }
        ctx.progress(99.9, "", "");
        if (blocked && withFiles == 0) {
            throw new DownloadFailedException(ReasonCode.BLOCKED,
                    "YouTube refused the requests (HTTP Error 429: Too Many Requests)."
                            + (blockedDetail == null ? "" : " " + blockedDetail));
        }
        return new Summary(entries, withFiles, blocked);
    }

    // ---- one yt-dlp call -------------------------------------------------------------------------------

    /** Runs {@code attempt}, retrying temporary failures with a growing pause (see {@link Retries}). */
    private Retries.Outcome<VideoSource> withRetries(CodeOptions options, DownloadContext ctx,
                                                     Retries.Attempt<VideoSource> attempt) {
        return Retries.run(options.retries(), options.delayMillis(), "[code]", ctx, sleeper, attempt);
    }

    /** Downloads the picture of the video without its sound, reads it, and deletes it again. */
    private List<ScreenReader.Shot> readScreen(Video video, int seconds, CodeOptions options, Path workDir,
                                               Path cookiesFile, String proxy, DownloadContext ctx,
                                               DoubleConsumer progress) {
        if (seconds <= 0) {
            throw new Failure(ReasonCode.ERROR, "the length of the video is not known");
        }
        if (limits.maxDurationSeconds() > 0 && seconds > limits.maxDurationSeconds()) {
            throw new Failure(ReasonCode.LIMIT_REACHED, "the video is longer than this server allows");
        }
        try {
            Files.createDirectories(workDir);
            List<String> command = command(cookiesFile, proxy);
            command.addAll(List.of("--no-playlist", "--no-warnings", "--no-progress", "--no-part", "-f",
                    "bv*[height<=1080]/b[height<=1080]"));
            if (limits.maxFileSizeBytes() > 0) {
                command.addAll(List.of("--max-filesize", Long.toString(limits.maxFileSizeBytes())));
            }
            Path file = workDir.resolve("video");
            command.addAll(List.of("-o", file.toString(), "--", "https://www.youtube.com/watch?v=" + video.id()));
            Retries.Outcome<Path> step = Retries.run(options.retries(), options.delayMillis(), "[code]", ctx, sleeper, () -> {
                call(command, ctx);
                return file;
            });
            if (step.value == null) {
                throw new Failure(step.reason, step.detail);
            }
            if (!Files.isRegularFile(file)) {
                // yt-dlp ends without an error when --max-filesize skips the video
                throw new Failure(ReasonCode.LIMIT_REACHED, "the video is larger than this server allows");
            }
            return screenReader.read(file, seconds, options.language(), options.minCodeLines(), workDir, ctx, progress);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create the folder for the pictures", e);
        } finally {
            FileSystemUtils.deleteRecursively(workDir.toFile());
        }
    }

    private static String language(List<ScreenReader.Shot> shots, CodeOptions options) {
        String all = String.join("\n", shots.stream().map(ScreenReader.Shot::code).toList());
        return options.language() != null ? options.language().label()
                : CodeFinder.detect(all).map(CodeLanguage::label).orElse("Unknown");
    }

    private static String screenFile(String title, String id, List<ScreenReader.Shot> shots) {
        StringBuilder out = new StringBuilder("Code read from the picture of a video (Beta)\n\n" + title + "\n\n"
                + "A computer read these letters from the picture, so expect mistakes: 0 and O, 1 and l, quotes and\n"
                + "brackets. Compare it with the video before you use it. Each part starts with a link to that moment.\n");
        for (ScreenReader.Shot shot : shots) {
            out.append(String.format(Locale.ROOT, "%n----- %d:%02d  https://www.youtube.com/watch?v=%s&t=%ds -----%n%n",
                    shot.seconds() / 60, shot.seconds() % 60, id, shot.seconds()).replace("\r", ""));
            out.append(shot.code()).append('\n');
        }
        return out.toString();
    }

    private List<String> command(Path cookiesFile, String proxy) {
        List<String> command = new ArrayList<>();
        command.add(ytDlpPath);
        command.addAll(List.of("--ignore-config", "--socket-timeout", "20"));
        if (cookiesFile != null) {
            command.addAll(List.of("--cookies", cookiesFile.toString()));
        }
        if (proxy != null && !proxy.isBlank()) {
            command.addAll(List.of("--proxy", proxy));
        }
        return command;
    }

    private VideoSource read(Video video, CodeOptions options, Path cookiesFile, String proxy, DownloadContext ctx) {
        List<String> command = command(cookiesFile, proxy);
        command.addAll(List.of("--dump-json", "--skip-download", "--no-playlist", "--no-warnings"));
        if (options.searchComments()) {
            command.addAll(List.of("--write-comments", "--extractor-args", COMMENT_ARGS));
        }
        command.add("--");
        command.add("https://www.youtube.com/watch?v=" + video.id());

        Deque<String> lines = call(command, ctx);
        String json = lines.stream().filter(l -> l.startsWith("{")).reduce((a, b) -> b).orElse(null);
        if (json == null) {
            throw new Failure(ReasonCode.ERROR, "yt-dlp did not return any information about the video.");
        }
        try {
            return VideoSource.fromMap(jsonParser.apply(json));
        } catch (RuntimeException e) {
            throw new Failure(ReasonCode.ERROR, "Could not read yt-dlp's answer.");
        }
    }

    /** Runs yt-dlp and returns the end of what it wrote; throws {@link Failure} when it failed. */
    private Deque<String> call(List<String> command, DownloadContext ctx) {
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
        if (exit != 0) {
            throw new Failure(YtDlpErrors.classify(String.join("\n", lines)), lastError(lines));
        }
        return lines;
    }

    private static String lastError(Deque<String> lines) {
        List<String> all = new ArrayList<>(lines);
        for (int i = all.size() - 1; i >= 0; i--) {
            String line = all.get(i).strip();
            if (line.startsWith("ERROR") || line.startsWith("WARNING")) {
                return line.length() <= 300 ? line : line.substring(0, 300) + "...";
            }
        }
        return "yt-dlp failed.";
    }

    private static CodeStatus statusFor(ReasonCode reason) {
        return switch (reason) {
            case BLOCKED -> CodeStatus.BLOCKED;
            case AGE_RESTRICTED -> CodeStatus.AGE_RESTRICTED;
            case PRIVATE, UNAVAILABLE, MEMBERS_ONLY -> CodeStatus.UNAVAILABLE;
            default -> CodeStatus.ERROR;
        };
    }

    // ---- small helpers ---------------------------------------------------------------------------------

    private static void write(Path dir, String name, String content) {
        try {
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(name), content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write " + name, e);
        }
    }

    private static CodeIndex.Entry failed(Video video, CodeStatus status, String detail) {
        return new CodeIndex.Entry(video.id(), firstNonBlank(video.title(), video.id()), status, null, null, null,
                List.of(), detail);
    }

    private static String display(Video video) {
        return firstNonBlank(video.title(), video.id());
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }
}
