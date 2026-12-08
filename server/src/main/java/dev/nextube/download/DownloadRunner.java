package dev.nextube.download;

import dev.nextube.core.DownloadArgs;
import dev.nextube.core.DownloadFailedException;
import dev.nextube.core.DownloadLimits;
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
import dev.nextube.storage.DiskUsage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * Runs one download job with yt-dlp (the Java counterpart of the Python {@code run_download}).
 * No Spring and no database: it takes a command executor and reports through a {@link DownloadContext}.
 *
 * <p>Everything a job writes goes into its own folder: the files under {@code <jobDir>/files} and the
 * list of finished videos in {@code <jobDir>/archive.txt}, which is what lets a retry pass (or a retry of
 * the job) skip what is already done.
 */
public final class DownloadRunner {

    /** Progress reports closer together than this are dropped, so a live stream stays light. */
    static final long MIN_PROGRESS_INTERVAL_NANOS = 250_000_000L;

    /** How often the job's folder is measured against the size limit. */
    static final long SIZE_CHECK_INTERVAL_NANOS = 2_000_000_000L;

    /** yt-dlp's exit code when it stopped because {@code --max-downloads} was reached. */
    static final int MAX_DOWNLOADS_REACHED = 101;

    private final String ytDlpPath;
    private final CommandExecutor executor;
    private final DownloadLimits limits;
    private final LongSupplier nanoClock;

    public DownloadRunner(String ytDlpPath, CommandExecutor executor) {
        this(ytDlpPath, executor, DownloadLimits.unlimited(), System::nanoTime);
    }

    public DownloadRunner(String ytDlpPath, CommandExecutor executor, DownloadLimits limits) {
        this(ytDlpPath, executor, limits, System::nanoTime);
    }

    DownloadRunner(String ytDlpPath, CommandExecutor executor, LongSupplier nanoClock) {
        this(ytDlpPath, executor, DownloadLimits.unlimited(), nanoClock);
    }

    DownloadRunner(String ytDlpPath, CommandExecutor executor, DownloadLimits limits, LongSupplier nanoClock) {
        this.ytDlpPath = ytDlpPath;
        this.executor = executor;
        this.limits = limits;
        this.nanoClock = nanoClock;
    }

    /** Stops a job that has written more than {@code maxJobBytes}. Measures at most every two seconds. */
    private final class SizeGuard {
        final AtomicBoolean exceeded = new AtomicBoolean();
        private final Path dir;
        private long lastCheck;
        private boolean checked;

        SizeGuard(Path dir) {
            this.dir = dir;
        }

        void check(DownloadContext ctx) {
            if (limits.maxJobBytes() <= 0 || exceeded.get()) {
                return;
            }
            long now = nanoClock.getAsLong();
            if (checked && now - lastCheck < SIZE_CHECK_INTERVAL_NANOS) {
                return;
            }
            checked = true;
            lastCheck = now;
            if (DiskUsage.bytesIn(dir) > limits.maxJobBytes()) {
                exceeded.set(true);
                ctx.log("[limit] This download passed the size limit of "
                        + Formatting.size(limits.maxJobBytes()) + "; stopping.");
            }
        }

        DownloadFailedException failure() {
            return new DownloadFailedException(ReasonCode.LIMIT_REACHED,
                    "This download is bigger than the allowed size (" + Formatting.size(limits.maxJobBytes())
                            + "), so it was stopped.");
        }
    }

    /**
     * Downloads everything the job asks for.
     *
     * @param jobDir      this job's own folder; created if missing
     * @param cookiesFile decrypted cookies for this job only, or null
     * @param proxy       proxy URL for this job, or null
     * @throws JobInterruptedException when the job was paused or cancelled
     * @throws DownloadFailedException when items still failed after every retry pass, or the job grew past
     *                                 its size limit
     * @throws NextubeException        for an unsupported link ({@code invalid_url}) or when yt-dlp
     *                                 cannot be started ({@code tool_missing})
     */
    public void run(DownloadJob job, DownloadContext ctx, Path jobDir, Path cookiesFile, String proxy) {
        YoutubeUrl source = YoutubeUrls.classify(job.url())
                .orElseThrow(() -> new NextubeException(ReasonCode.INVALID_URL));
        DownloadOptions options = job.options() != null ? job.options() : DownloadOptions.defaults();

        Path baseDir = jobDir.resolve("files");
        Path archive = jobDir.resolve("archive.txt");
        try {
            Files.createDirectories(baseDir);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create the download folder", e);
        }

        String sourceName = job.title() != null && !job.title().isBlank() ? job.title() : source.id();
        List<String> command = new ArrayList<>();
        command.add(ytDlpPath);
        command.add("--ignore-config");
        command.addAll(DownloadArgs.build(options, source.kind(), sourceName, baseDir, archive,
                cookiesFile, proxy, limits));
        command.addAll(List.of("--newline", "--progress-template", ProgressLine.TEMPLATE));
        command.add("--"); // everything after this is a URL, never an option
        command.add(source.url());

        int passes = options.retryPasses();
        ctx.log("[nextube] Starting " + source.kind().name().toLowerCase(java.util.Locale.ROOT) + " download: "
                + (job.title() != null ? job.title() : source.url()));

        String[] lastError = {""};
        long[] lastEmit = {0};
        boolean[] emitted = {false};
        SizeGuard guard = new SizeGuard(baseDir);
        BooleanSupplier stop = () -> ctx.shouldStop() || guard.exceeded.get();

        for (int attempt = 1; attempt <= passes; attempt++) {
            if (ctx.shouldStop()) {
                throw new JobInterruptedException();
            }
            if (guard.exceeded.get()) {
                throw guard.failure();
            }
            int exitCode;
            try {
                exitCode = executor.run(command, line -> {
                    handleLine(line, ctx, lastError, lastEmit, emitted);
                    guard.check(ctx);
                }, stop);
            } catch (JobInterruptedException e) {
                if (guard.exceeded.get() && !ctx.shouldStop()) {
                    throw guard.failure(); // we stopped it because of the size limit, not the person
                }
                throw e;
            } catch (IOException e) {
                throw new NextubeException(ReasonCode.TOOL_MISSING, e);
            }
            guard.check(ctx);
            if (exitCode == 0) {
                return;
            }
            if (exitCode == MAX_DOWNLOADS_REACHED && limits.maxItems() > 0) {
                ctx.log("[limit] Stopped after " + limits.maxItems()
                        + " videos, the most one download may fetch. Start another for the rest.");
                return;
            }
            if (guard.exceeded.get()) {
                throw guard.failure();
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
