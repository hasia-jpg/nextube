package dev.nextube.transcripts;

import dev.nextube.api.ClientLimits;
import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import dev.nextube.core.SessionId;
import dev.nextube.jobs.JobManager;
import dev.nextube.storage.JobStorage;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Searches every transcript this browser has made (FR-20). Only the caller's own jobs are ever read. */
@RestController
@RequestMapping("/api/transcripts")
public class TranscriptSearchController {

    public static final String SESSION_HEADER = "X-Nextube-Session";

    private final JobManager manager;
    private final JobStorage storage;
    private final ClientLimits limits;

    public TranscriptSearchController(JobManager manager, JobStorage storage, ClientLimits limits) {
        this.manager = manager;
        this.storage = storage;
        this.limits = limits;
    }

    @GetMapping("/search")
    public TranscriptSearch.Result search(
            @RequestHeader(name = SESSION_HEADER, required = false) String session,
            @RequestParam(name = "q", required = false) String query, HttpServletRequest http) {
        String owner = SessionId.require(session, null);
        String wanted = query == null ? "" : query.strip();
        if (wanted.length() < TranscriptSearch.MIN_QUERY || wanted.length() > TranscriptSearch.MAX_QUERY) {
            throw new NextubeException(ReasonCode.INVALID_OPTIONS, "Search for between "
                    + TranscriptSearch.MIN_QUERY + " and " + TranscriptSearch.MAX_QUERY + " characters.");
        }
        limits.checkSearch(http);
        String key = JobStorage.keyOf(owner);
        List<TranscriptSearch.Source> sources = manager.list(owner).stream()
                .map(job -> new TranscriptSearch.Source(job.id(), storage.jobDir(key, job.id()))).toList();
        return TranscriptSearch.search(sources, wanted);
    }
}
