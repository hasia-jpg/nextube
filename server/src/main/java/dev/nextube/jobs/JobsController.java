package dev.nextube.jobs;

import dev.nextube.core.DownloadOptions;
import dev.nextube.core.Formatting;
import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import dev.nextube.core.YoutubeUrl;
import dev.nextube.core.YoutubeUrls;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** The queue API: create, list, pause, resume, cancel, retry, and live events. */
@RestController
@RequestMapping("/api/jobs")
public class JobsController {

    private static final long PING_SECONDS = 15;

    private final JobManager manager;

    public JobsController(JobManager manager) {
        this.manager = manager;
    }

    /**
     * Only {@code url} is required. Everything inside {@code options} is optional and validated when the
     * JSON is read ({@link DownloadOptions}).
     */
    public record CreateJobRequest(String type,
                                   @NotBlank @Size(max = 500) String url,
                                   @Size(max = 200) String title,
                                   @Size(max = 500) String thumbnail,
                                   @Valid DownloadOptions options) {
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public JobView create(@Valid @RequestBody CreateJobRequest request) {
        if (request.type() != null && !request.type().equals("download")) {
            throw new NextubeException(ReasonCode.INVALID_OPTIONS, "type must be \"download\"");
        }
        YoutubeUrl source = YoutubeUrls.classify(request.url())
                .orElseThrow(() -> new NextubeException(ReasonCode.INVALID_URL));
        DownloadOptions options = request.options() != null ? request.options() : DownloadOptions.defaults();
        String title = request.title() != null && !request.title().isBlank()
                ? request.title().strip() : source.url();
        String thumbnail = request.thumbnail() != null && !request.thumbnail().isBlank()
                ? request.thumbnail()
                : (source.kind() == YoutubeUrl.Kind.VIDEO ? Formatting.thumbnailFor(source.id()) : "");
        return manager.create(new JobManager.NewJob(source.url(), title, sourceType(source.kind()), options,
                options.formatLabel(), thumbnail));
    }

    @GetMapping
    public List<JobView> list() {
        return manager.list();
    }

    @GetMapping("/{id}")
    public JobView get(@PathVariable String id) {
        return manager.get(id);
    }

    @PostMapping("/{id}/pause")
    public JobView pause(@PathVariable String id) {
        return manager.pause(id);
    }

    @PostMapping("/{id}/resume")
    public JobView resume(@PathVariable String id) {
        return manager.resume(id);
    }

    @PostMapping("/{id}/cancel")
    public JobView cancel(@PathVariable String id) {
        return manager.cancel(id);
    }

    @PostMapping("/{id}/retry")
    public JobView retry(@PathVariable String id) {
        return manager.retry(id);
    }

    /**
     * Live updates. The first event is {@code snapshot} (the whole job), then {@code state},
     * {@code progress} and {@code log} events as they happen. The stream ends when the job reaches
     * completed, failed or cancelled; a paused job keeps it open. A comment line is sent every
     * 15 seconds so proxies do not close an idle connection.
     */
    @GetMapping(path = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@PathVariable String id, HttpServletResponse response) {
        Subscription subscription = manager.subscribe(id); // a missing job is a 404 before any stream starts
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
