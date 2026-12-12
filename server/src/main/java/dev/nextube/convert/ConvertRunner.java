package dev.nextube.convert;

import dev.nextube.core.DownloadFailedException;
import dev.nextube.core.Formatting;
import dev.nextube.core.JobInterruptedException;
import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import dev.nextube.download.DownloadContext;
import dev.nextube.process.CommandExecutor;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;

/**
 * Converts files that already exist (the finished files of one of the person's own jobs) with ffmpeg, one
 * after the other, into this job's {@code files} folder.
 *
 * <p>The inputs are paths the server resolved and checked when the job was created; they never come from
 * text the browser sent at run time. A file that cannot be converted (no sound to extract, damaged, already
 * deleted) is reported and the rest carry on. A job that converted nothing fails.
 */
public final class ConvertRunner {

    private static final int KEPT_OUTPUT_LINES = 60;

    /**
     * @param source      the file to convert, an absolute path inside a job folder
     * @param displayName the file's own name, used to name the result
     */
    public record Input(Path source, String displayName) {
    }

    public record ConvertJob(String heading, List<Input> inputs, ConvertOptions options) {
    }

    /** @param converted how many files were written; {@code problems} lists what went wrong with the others */
    public record Summary(int converted, List<String> problems) {

        /** @throws DownloadFailedException when nothing was converted */
        public void requireConverted() {
            if (converted > 0) {
                return;
            }
            throw new DownloadFailedException(ReasonCode.ERROR, "Nothing could be converted"
                    + (problems.isEmpty() ? "." : ": " + String.join(" ", problems)));
        }
    }

    private final String ffmpegPath;
    private final CommandExecutor executor;

    public ConvertRunner(String ffmpegPath, CommandExecutor executor) {
        this.ffmpegPath = ffmpegPath;
        this.executor = executor;
    }

    /**
     * @throws JobInterruptedException when the job was paused or cancelled (the unfinished file is removed)
     * @throws NextubeException        {@code tool_missing} when ffmpeg cannot be started
     */
    public Summary run(ConvertJob job, DownloadContext ctx, Path jobDir) {
        Path filesDir = jobDir.resolve("files");
        try {
            Files.createDirectories(filesDir);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create the files folder", e);
        }
        ConvertOptions options = job.options();
        List<Input> inputs = job.inputs();
        List<String> problems = new ArrayList<>();
        int converted = 0;

        for (int i = 0; i < inputs.size(); i++) {
            Input input = inputs.get(i);
            if (ctx.shouldStop()) {
                throw new JobInterruptedException();
            }
            String label = (i + 1) + "/" + inputs.size() + " " + input.displayName();
            ctx.progress(Math.min(99.9, i * 100.0 / inputs.size()), "", "");
            if (!Files.isRegularFile(input.source())) {
                problems.add(input.displayName() + ": the file is no longer available.");
                ctx.log("[convert] " + label + ": the file is no longer available");
                continue;
            }

            Path output = uniqueOutput(filesDir, input.displayName(), options.format());
            FfmpegProgress progress = new FfmpegProgress();
            Deque<String> tail = new ArrayDeque<>();
            int exit;
            try {
                final int index = i;
                exit = executor.run(FfmpegArgs.build(ffmpegPath, options, input.source(), output), line -> {
                    if (tail.size() >= KEPT_OUTPUT_LINES) {
                        tail.removeFirst();
                    }
                    tail.addLast(line);
                    OptionalDouble percent = progress.feed(line);
                    if (percent.isPresent()) {
                        ctx.progress(Math.min(99.9, (index + percent.getAsDouble() / 100.0) * 100.0 / inputs.size()),
                                progress.speed(), "");
                    }
                }, ctx::shouldStop);
            } catch (JobInterruptedException e) {
                deleteQuietly(output);
                throw e;
            } catch (IOException e) {
                deleteQuietly(output);
                throw new NextubeException(ReasonCode.TOOL_MISSING, e);
            }

            if (exit != 0 || !isNonEmpty(output)) {
                deleteQuietly(output);
                String why = explain(new ArrayList<>(tail), options.format().audioOnly());
                problems.add(input.displayName() + ": " + why);
                ctx.log("[convert] " + label + ": failed (" + why + ")");
                continue;
            }
            converted++;
            ctx.log("[convert] " + label + " -> " + output.getFileName() + " (" + readableSize(output) + ")");
        }
        ctx.progress(99.9, "", "");
        return new Summary(converted, problems);
    }

    /** A name in {@code filesDir} that is free: {@code Lecture.mp3}, then {@code Lecture (2).mp3}, and so on. */
    static Path uniqueOutput(Path filesDir, String sourceName, ConvertFormat format) {
        String base = sourceName;
        int dot = base.lastIndexOf('.');
        if (dot > 0) {
            base = base.substring(0, dot);
        }
        base = Formatting.safeName(base, "converted");
        Path candidate = filesDir.resolve(base + "." + format.extension());
        for (int n = 2; Files.exists(candidate); n++) {
            candidate = filesDir.resolve(base + " (" + n + ")." + format.extension());
        }
        return candidate;
    }

    /** A plain sentence for what ffmpeg's last lines say went wrong. */
    static String explain(List<String> lines, boolean audioTarget) {
        String all = String.join("\n", lines).toLowerCase(Locale.ROOT);
        if (all.contains("does not contain any stream") || all.contains("matches no streams")) {
            return audioTarget ? "this file has no sound to extract." : "this file has no video to convert.";
        }
        if (all.contains("invalid data found") || all.contains("moov atom not found")) {
            return "the file is damaged or is not a media file.";
        }
        if (all.contains("no space left")) {
            return "the server ran out of disk space.";
        }
        for (int i = lines.size() - 1; i >= 0; i--) {
            String line = lines.get(i).strip();
            String lower = line.toLowerCase(Locale.ROOT);
            if (lower.contains("error") || lower.contains("unknown encoder") || lower.contains("unrecognized option")) {
                return line.length() <= 200 ? line : line.substring(0, 200) + "...";
            }
        }
        return "ffmpeg could not convert this file.";
    }

    private static boolean isNonEmpty(Path file) {
        try {
            return Files.isRegularFile(file) && Files.size(file) > 0;
        } catch (IOException e) {
            return false;
        }
    }

    private static String readableSize(Path file) {
        try {
            return Formatting.size(Files.size(file));
        } catch (IOException e) {
            return "?";
        }
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // the job folder is deleted as a whole later
        }
    }
}
