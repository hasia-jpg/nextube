package dev.nextube.jobs;

import dev.nextube.api.ClientLimits;
import dev.nextube.core.DownloadLimits;
import dev.nextube.core.DownloadOptions;
import dev.nextube.core.Formatting;
import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import dev.nextube.core.SessionId;
import dev.nextube.core.YoutubeUrl;
import dev.nextube.core.YoutubeUrls;
import dev.nextube.storage.JobStorage;
import dev.nextube.code.CodeOptions;
import dev.nextube.code.CodeRunner;
import dev.nextube.convert.ConvertOptions;
import dev.nextube.convert.ConvertRunner;
import dev.nextube.storage.StorageQuota;
import dev.nextube.transcripts.TranscriptOptions;
import dev.nextube.transcripts.TranscriptRunner;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * The queue API: create, list, pause, resume, cancel, retry, and live events.
 *
 * <p>There are no accounts. Every call carries the browser's anonymous id in the
 * {@code X-Nextube-Session} header (the live-events call may use a {@code session} query parameter
 * instead, because browsers cannot set headers on an EventSource) and only sees that id's jobs.
 */
@RestController
@RequestMapping("/api/jobs")
public class JobsController {

    public static final String SESSION_HEADER = "X-Nextube-Session";

    private static final long PING_SECONDS = 15;

    private final JobManager manager;
    private final ClientLimits limits;
    private final StorageQuota quota;
    private final DownloadLimits downloadLimits;
    private final JobStorage storage;

    public JobsController(JobManager manager, ClientLimits limits, StorageQuota quota,
                          DownloadLimits downloadLimits, JobStorage storage) {
        this.manager = manager;
        this.limits = limits;
        this.quota = quota;
        this.downloadLimits = downloadLimits;
        this.storage = storage;
    }

    /**
     * Only {@code url} is required. Everything inside {@code options} is optional and validated when the
     * JSON is read ({@link DownloadOptions}).
     */
    public record CreateJobRequest(String type,
                                   @NotBlank @Size(max = 500) String url,
                                   @Size(max = 200) String title,
                                   @Size(max = 500) String thumbnail,
                                   @Valid DownloadOptions options,
                                   @Size(max = 500) List<@Size(max = 40) String> videoIds,
                                   @Size(max = 500) List<@Size(max = 200) String> videoTitles,
                                   @Valid TranscriptSettings transcript,
                                   @Valid CodeSettings code,
                                   @Size(max = 64) String sourceJobId,
                                   @Size(max = 50) List<@Size(max = 500) String> files,
                                   @Valid ConvertSettings convert) {
    }

    /** The settings of a convert job; anything left out takes the default (see {@link ConvertOptions}). */
    public record ConvertSettings(String format, Integer audioKbps, String videoQuality) {
    }

    /** Files with these endings can be converted; anything else is refused. */
    private static final java.util.Set<String> MEDIA_EXTENSIONS = java.util.Set.of("mp4", "mkv", "webm", "mov", "avi",
            "flv", "m4v", "mpg", "mpeg", "3gp", "m4a", "mp3", "opus", "ogg", "oga", "wav", "flac", "aac", "wma");

    /** The settings of a code job; anything left out takes the default (see {@link CodeOptions}). */
    public record CodeSettings(String language, Boolean wrapInClass, Boolean searchComments, Integer minCodeLines,
                               Integer delayMillis, Integer retries, Boolean downloadRepos) {
    }

    /** The settings of a transcript job; anything left out takes the default (see {@link TranscriptOptions}). */
    public record TranscriptSettings(List<String> formats, List<String> languages, Boolean anyLanguage,
                                     Boolean timestamps, Boolean combine, Integer delayMillis, Integer retries) {
    }

    /** No transcript job may ask for more videos than this, whatever the download limit says. */
    static final int MAX_TRANSCRIPT_VIDEOS = 500;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public JobView create(@RequestHeader(name = SESSION_HEADER, required = false) String session,
                          @Valid @RequestBody CreateJobRequest request, HttpServletRequest http) {
        String owner = SessionId.require(session, null);
        limits.checkCreate(http);
        quota.checkRoom(JobStorage.keyOf(owner));
        boolean isTranscript = "transcript".equals(request.type());
        boolean isCode = "code".equals(request.type());
        boolean isConvert = "convert".equals(request.type());
        if (request.type() != null && !isTranscript && !isCode && !isConvert && !request.type().equals("download")) {
            throw new NextubeException(ReasonCode.INVALID_OPTIONS,
                    "type must be \"download\", \"transcript\", \"code\" or \"convert\"");
        }
        if (isConvert) {
            return createConvert(owner, request);
        }
        YoutubeUrl source = YoutubeUrls.classify(request.url())
                .orElseThrow(() -> new NextubeException(ReasonCode.INVALID_URL));
        if (isTranscript) {
            return createTranscript(owner, request, source);
        }
        if (isCode) {
            return createCode(owner, request, source);
        }
        DownloadOptions options = request.options() != null ? request.options() : DownloadOptions.defaults();
        int maxItems = downloadLimits.maxItems();
        if (maxItems > 0 && options.selectedIds() != null && options.selectedIds().size() > maxItems) {
            throw new NextubeException(ReasonCode.LIMIT_REACHED, "You can download at most " + maxItems
                    + " videos at a time. Untick some and try again.");
        }
        String title = request.title() != null && !request.title().isBlank()
                ? request.title().strip() : source.url();
        String thumbnail = request.thumbnail() != null && !request.thumbnail().isBlank()
                ? request.thumbnail()
                : (source.kind() == YoutubeUrl.Kind.VIDEO ? Formatting.thumbnailFor(source.id()) : "");
        return manager.create(owner, new JobManager.NewJob(source.url(), title, sourceType(source.kind()), options,
                options.formatLabel(), thumbnail));
    }

    private JobView createTranscript(String owner, CreateJobRequest request, YoutubeUrl source) {
        List<String> ids = distinctIds(request.videoIds());
        int cap = downloadLimits.maxItems() > 0
                ? Math.min(downloadLimits.maxItems(), MAX_TRANSCRIPT_VIDEOS) : MAX_TRANSCRIPT_VIDEOS;
        if (ids.size() > cap) {
            throw new NextubeException(ReasonCode.LIMIT_REACHED, "You can get transcripts for at most " + cap
                    + " videos at a time. Untick some and try again.");
        }
        TranscriptSettings t = request.transcript();
        TranscriptOptions options = t == null
                ? TranscriptOptions.defaults()
                : TranscriptOptions.of(t.formats(), t.languages(), t.anyLanguage(), t.timestamps(), t.combine(),
                        t.delayMillis(), t.retries());

        // titles go with ids by position in the list the browser sent (before repeats were dropped)
        List<String> titles = request.videoTitles() == null ? List.of() : request.videoTitles();
        java.util.Map<String, String> titleById = new java.util.HashMap<>();
        for (int i = 0; i < request.videoIds().size(); i++) {
            String given = i < titles.size() ? titles.get(i) : null;
            if (given != null && !given.isBlank()) {
                titleById.putIfAbsent(request.videoIds().get(i), given.strip());
            }
        }
        List<TranscriptRunner.Video> videos = new java.util.ArrayList<>();
        for (String id : ids) {
            videos.add(new TranscriptRunner.Video(id, titleById.get(id)));
        }
        String title = request.title() != null && !request.title().isBlank()
                ? request.title().strip() : source.url();
        TranscriptRunner.TranscriptJob work = new TranscriptRunner.TranscriptJob(
                request.title() != null && !request.title().isBlank() ? request.title().strip() : null,
                videos, options);
        String label = "Transcript · " + options.formats().stream()
                .sorted(java.util.Comparator.comparing(Enum::ordinal))
                .map(f -> f.extension().toUpperCase(java.util.Locale.ROOT))
                .collect(java.util.stream.Collectors.joining("/"));
        String thumbnail = request.thumbnail() != null && !request.thumbnail().isBlank()
                ? request.thumbnail() : Formatting.thumbnailFor(ids.get(0));
        return manager.create(owner, new JobManager.NewJob(source.url(), title, sourceType(source.kind()),
                DownloadOptions.defaults(), label, thumbnail, work));
    }

    /**
     * Converts files of one of the person's own finished jobs. Each file is looked up by the same safe
     * resolution the download links use, so a path can never leave that job's folder, and a job that belongs
     * to another session is answered as if it did not exist.
     */
    private JobView createConvert(String owner, CreateJobRequest request) {
        if (request.sourceJobId() == null || request.sourceJobId().isBlank()) {
            throw new NextubeException(ReasonCode.INVALID_OPTIONS, "sourceJobId is required");
        }
        JobView sourceJob = manager.get(owner, request.sourceJobId());
        if (!"completed".equals(sourceJob.state())) {
            throw new NextubeException(ReasonCode.INVALID_OPTIONS, "Pick a job that has finished.");
        }
        if (request.files() == null || request.files().isEmpty()) {
            throw new NextubeException(ReasonCode.INVALID_OPTIONS, "files must list at least one file");
        }
        ConvertSettings c = request.convert();
        ConvertOptions options = c == null
                ? ConvertOptions.defaults()
                : ConvertOptions.of(c.format(), c.audioKbps(), c.videoQuality());

        String ownerKey = JobStorage.keyOf(owner);
        java.util.LinkedHashSet<String> wanted = new java.util.LinkedHashSet<>(request.files());
        if (wanted.size() > ConvertOptions.MAX_FILES) {
            throw new NextubeException(ReasonCode.LIMIT_REACHED, "You can convert at most "
                    + ConvertOptions.MAX_FILES + " files at a time.");
        }
        List<ConvertRunner.Input> inputs = new java.util.ArrayList<>();
        for (String relative : wanted) {
            String name = relative == null ? "" : relative.substring(relative.lastIndexOf('/') + 1);
            String extension = name.lastIndexOf('.') > 0
                    ? name.substring(name.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT) : "";
            if (!MEDIA_EXTENSIONS.contains(extension)) {
                throw new NextubeException(ReasonCode.INVALID_OPTIONS, "Only audio and video files can be converted.");
            }
            java.nio.file.Path file = storage.resolveFile(ownerKey, request.sourceJobId(), relative)
                    .orElseThrow(() -> new NextubeException(ReasonCode.INVALID_OPTIONS,
                            "A selected file is not available any more."));
            inputs.add(new ConvertRunner.Input(file, file.getFileName().toString()));
        }
        String heading = sourceJob.title() == null ? "" : sourceJob.title();
        String title = "Convert: " + (heading.length() > 150 ? heading.substring(0, 150) : heading);
        return manager.create(owner, new JobManager.NewJob(sourceJob.sourceUrl(), title, "Convert",
                DownloadOptions.defaults(), options.label(), sourceJob.thumbnail(), null, null,
                new ConvertRunner.ConvertJob(heading, inputs, options)));
    }

    private JobView createCode(String owner, CreateJobRequest request, YoutubeUrl source) {
        List<String> ids = distinctIds(request.videoIds());
        int cap = downloadLimits.maxItems() > 0
                ? Math.min(downloadLimits.maxItems(), CodeOptions.MAX_VIDEOS) : CodeOptions.MAX_VIDEOS;
        if (ids.size() > cap) {
            throw new NextubeException(ReasonCode.LIMIT_REACHED, "You can collect code from at most " + cap
                    + " videos at a time. Untick some and try again.");
        }
        CodeSettings c = request.code();
        CodeOptions options = c == null
                ? CodeOptions.defaults()
                : CodeOptions.of(c.language(), c.wrapInClass(), c.searchComments(), c.minCodeLines(), c.delayMillis(),
                        c.retries(), c.downloadRepos());

        List<String> titles = request.videoTitles() == null ? List.of() : request.videoTitles();
        java.util.Map<String, String> titleById = new java.util.HashMap<>();
        for (int i = 0; i < request.videoIds().size(); i++) {
            String given = i < titles.size() ? titles.get(i) : null;
            if (given != null && !given.isBlank()) {
                titleById.putIfAbsent(request.videoIds().get(i), given.strip());
            }
        }
        List<CodeRunner.Video> videos = new java.util.ArrayList<>();
        for (String id : ids) {
            videos.add(new CodeRunner.Video(id, titleById.get(id)));
        }
        String heading = request.title() != null && !request.title().isBlank() ? request.title().strip() : null;
        String thumbnail = request.thumbnail() != null && !request.thumbnail().isBlank()
                ? request.thumbnail() : Formatting.thumbnailFor(ids.get(0));
        String label = "Code · " + (options.language() == null ? "auto" : options.language().label());
        return manager.create(owner, new JobManager.NewJob(source.url(), heading != null ? heading : source.url(),
                sourceType(source.kind()), DownloadOptions.defaults(), label, thumbnail, null,
                new CodeRunner.CodeJob(heading, videos, options)));
    }

    /** At least one id, every id a plausible video id, repeats dropped (the first one wins). */
    static List<String> distinctIds(List<String> given) {
        if (given == null || given.isEmpty()) {
            throw new NextubeException(ReasonCode.INVALID_OPTIONS, "videoIds must list at least one video");
        }
        java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
        for (String id : given) {
            if (id == null || !id.matches("[A-Za-z0-9_-]{11}")) {
                throw new NextubeException(ReasonCode.INVALID_OPTIONS, "videoIds must be YouTube video ids");
            }
            seen.add(id);
        }
        return List.copyOf(seen);
    }

    @GetMapping
    public List<JobView> list(@RequestHeader(name = SESSION_HEADER, required = false) String session) {
        return manager.list(SessionId.require(session, null));
    }

    @GetMapping("/{id}")
    public JobView get(@RequestHeader(name = SESSION_HEADER, required = false) String session,
                       @PathVariable String id) {
        return manager.get(SessionId.require(session, null), id);
    }

    @PostMapping("/{id}/pause")
    public JobView pause(@RequestHeader(name = SESSION_HEADER, required = false) String session,
                         @PathVariable String id) {
        return manager.pause(SessionId.require(session, null), id);
    }

    @PostMapping("/{id}/resume")
    public JobView resume(@RequestHeader(name = SESSION_HEADER, required = false) String session,
                         @PathVariable String id) {
        return manager.resume(SessionId.require(session, null), id);
    }

    @PostMapping("/{id}/cancel")
    public JobView cancel(@RequestHeader(name = SESSION_HEADER, required = false) String session,
                         @PathVariable String id) {
        return manager.cancel(SessionId.require(session, null), id);
    }

    @PostMapping("/{id}/retry")
    public JobView retry(@RequestHeader(name = SESSION_HEADER, required = false) String session,
                         @PathVariable String id) {
        return manager.retry(SessionId.require(session, null), id);
    }

    /**
     * Live updates. The first event is {@code snapshot} (the whole job), then {@code state},
     * {@code progress} and {@code log} events as they happen. The stream ends when the job reaches
     * completed, failed or cancelled; a paused job keeps it open. A comment line is sent every
     * 15 seconds so proxies do not close an idle connection.
     */
    @GetMapping(path = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@RequestHeader(name = SESSION_HEADER, required = false) String sessionHeader,
                             @RequestParam(name = "session", required = false) String sessionParam,
                             @PathVariable String id, HttpServletResponse response) {
        String owner = SessionId.require(sessionHeader, sessionParam);
        // a missing or foreign job is a 404 before any stream starts
        Subscription subscription = manager.subscribe(owner, id);
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");
        SseEmitter emitter = new SseEmitter(0L); // no timeout; ends with the job or the client
        Thread worker = Thread.ofVirtual().start(() -> stream(subscription, emitter));
        Runnable stop = () -> {
            subscription.close();
            worker.interrupt();
        };
        emitter.onCompletion(stop);
        emitter.onTimeout(stop);
        emitter.onError(error -> stop.run());
        return emitter;
    }

    private static void stream(Subscription subscription, SseEmitter emitter) {
        try {
            emitter.send(SseEmitter.event().name("snapshot").data(subscription.snapshot(),
                    MediaType.APPLICATION_JSON));
            if (JobState.isTerminal(subscription.snapshot().state())) {
                emitter.complete();
                return;
            }
            while (true) {
                JobEvent event = subscription.events().poll(PING_SECONDS, TimeUnit.SECONDS);
                if (event == null) {
                    emitter.send(SseEmitter.event().comment("ping"));
                    continue;
                }
                emitter.send(SseEmitter.event().name(event.type()).data(event, MediaType.APPLICATION_JSON));
                if (event instanceof JobEvent.StateEvent state && JobState.isTerminal(state.state())) {
                    emitter.complete();
                    return;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | IllegalStateException e) {
            // the client went away; nothing to report
        } catch (RuntimeException e) {
            emitter.completeWithError(e);
        } finally {
            subscription.close();
        }
    }

    private static String sourceType(YoutubeUrl.Kind kind) {
        return switch (kind) {
            case VIDEO -> "Video";
            case PLAYLIST -> "Playlist";
            case CHANNEL -> "Channel";
        };
    }
}
