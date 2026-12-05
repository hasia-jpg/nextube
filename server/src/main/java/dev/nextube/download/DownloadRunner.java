package dev.nextube.download;

import dev.nextube.core.DownloadArgs;
import dev.nextube.core.DownloadFailedException;
import dev.nextube.core.DownloadOptions;
import dev.nextube.core.Formatting;
import dev.nextube.core.JobInterruptedException;
import dev.nextube.core.NextubeException;
import dev.nextube.core.ProgressLine;
import dev.nextube.core.ReasonCode;
import dev.nextube.core.YoutubeUrl;
import dev.nextube.core.YoutubeUrls;
import dev.nextube.core.YtDlpErrors;
import dev.nextube.process.CommandExecutor;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Runs one download job with yt-dlp (the Java counterpart of the Python {@code run_download}).
 * No Spring and no database: it takes a command executor and reports through a {@link DownloadContext}.
 */
public final class DownloadRunner {

    /** Progress reports closer together than this are dropped, so a live stream stays light. */
    static final long MIN_PROGRESS_INTERVAL_NANOS = 250_000_000L;

    private final String ytDlpPath;
    private final CommandExecutor executor;
    private final LongSupplier nanoClock;

    public DownloadRunner(String ytDlpPath, CommandExecutor executor) {
        this(ytDlpPath, executor, System::nanoTime);
    }

    DownloadRunner(String ytDlpPath, CommandExecutor executor, LongSupplier nanoClock) {
        this.ytDlpPath = ytDlpPath;
        this.executor = executor;
        this.nanoClock = nanoClock;
    }

    /** Where the list of finished videos for a source is kept. */
    public static Path archivePath(Path dataDir, String sourceId) {
        return dataDir.resolve("archive").resolve(Formatting.safeName(sourceId, "misc") + ".txt");
    }

    /** The folder files are written to. */
    public static Path libraryDir(Path dataDir) {
        return dataDir.resolve("library").resolve("local");
    }

    /**
     * Downloads everything the job asks for.
     *
     * @param cookiesFile decrypted cookies for this job only, or null
     * @param proxy       proxy URL for this job, or null
     * @throws JobInterruptedException when the job was paused or cancelled
     * @throws DownloadFailedException when items still failed after every retry pass
     * @throws NextubeException        for an unsupported link ({@code invalid_url}) or when yt-dlp
     *                                 cannot be started ({@code tool_missing})
     */
    public void run(DownloadJob job, DownloadContext ctx, Path dataDir, Path cookiesFile, String proxy) {
        YoutubeUrl source = YoutubeUrls.classify(job.url())
                .orElseThrow(() -> new NextubeException(ReasonCode.INVALID_URL));
        DownloadOptions options = job.options() != null ? job.options() : DownloadOptions.defaults();

        Path baseDir = libraryDir(dataDir);
        Path archive = archivePath(dataDir, source.id());
        try {
            Files.createDirectories(baseDir);
            Files.createDirectories(archive.getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create the download folders", e);
        }

        String sourceName = job.title() != null && !job.title().isBlank() ? job.title() : source.id();
        List<String> command = new ArrayList<>();
        command.add(ytDlpPath);
        command.add("--ignore-config");
        command.addAll(DownloadArgs.build(options, source.kind(), sourceName, baseDir, archive,
                cookiesFile, proxy));
        command.addAll(List.of("--newline", "--progress-template", ProgressLine.TEMPLATE));
        command.add("--"); // everything after this is a URL, never an option
        command.add(source.url());

        int passes = options.retryPasses();
        ctx.log("[nextube] Starting " + source.kind().name().toLowerCase(java.util.Locale.ROOT) + " download: "
                + (job.title() != null ? job.title() : source.url()));

        String[] lastError = {""};
        long[] lastEmit = {0};
        boolean[] emitted = {false};

        for (int attempt = 1; attempt <= passes; attempt++) {
            if (ctx.shouldStop()) {
                throw new JobInterruptedException();
            }
            int exitCode;
            try {
                exitCode = executor.run(command,
                        line -> handleLine(line, ctx, lastError, lastEmit, emitted), ctx::shouldStop);
            } catch (IOException e) {
                throw new NextubeException(ReasonCode.TOOL_MISSING, e);
            }
            if (exitCode == 0) {
                return;
            }
            if (ctx.shouldStop()) {
                throw new JobInterruptedException();
            }
            ctx.log("[retry] pass " + attempt + "/" + passes
                    + " had errors; retrying the remaining items");
        }
        String detail = lastError[0].isEmpty() ? "Some items could not be downloaded" : lastError[0];
        throw new DownloadFailedException(YtDlpErrors.classify(lastError[0]), detail);
    }

    private void handleLine(String line, DownloadContext ctx, String[] lastError, long[] lastEmit,
                            boolean[] emitted) {
        if (line == null || line.isBlank()) {
            return;
        }
        var progress = ProgressLine.parse(line);
        if (progress.isPresent()) {
            ProgressLine p = progress.get();
            long now = nanoClock.getAsLong();
            if ("downloading".equals(p.status())
                    && (!emitted[0] || now - lastEmit[0] >= MIN_PROGRESS_INTERVAL_NANOS)) {
                emitted[0] = true;
                lastEmit[0] = now;
                ctx.progress(p.overallPercent(), p.speedText(), p.etaText());
            }
            return;
        }
        if (line.startsWith("ERROR:")) {
            lastError[0] = line;
        }
        ctx.log(line);
    }
}
