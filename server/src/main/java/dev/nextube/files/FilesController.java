package dev.nextube.files;

import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import dev.nextube.core.SessionId;
import dev.nextube.jobs.JobManager;
import dev.nextube.storage.ContentDispositions;
import dev.nextube.storage.DownloadLinks;
import dev.nextube.storage.DownloadLinks.Kind;
import dev.nextube.storage.DownloadLinks.Target;
import dev.nextube.storage.JobStorage;
import dev.nextube.storage.StoredFile;
import dev.nextube.storage.ZipStreamer;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Getting the results out: list a job's files, delete a job with its files, and fetch a file or a ZIP.
 *
 * <p>Listing and deleting need the session header, like every job call. Fetching does not: a browser
 * follows a plain link, which cannot carry a header, and the session id must not go into a URL. So the
 * listing hands out signed links (see {@link DownloadLinks}) that work for a few minutes.
 */
@RestController
@RequestMapping("/api")
public class FilesController {

    public static final String SESSION_HEADER = "X-Nextube-Session";

    public record FileView(String path, String name, long size, String modifiedAt, String url) {
    }

    /** {@code zipUrl} is null when there are no files yet. */
    public record JobFilesView(List<FileView> files, String zipUrl, long totalSize) {
    }

    private final JobManager manager;
    private final JobStorage storage;
    private final DownloadLinks links;

    public FilesController(JobManager manager, JobStorage storage, DownloadLinks links) {
        this.manager = manager;
        this.storage = storage;
        this.links = links;
    }

    @GetMapping("/jobs/{id}/files")
    public JobFilesView files(@RequestHeader(name = SESSION_HEADER, required = false) String session,
                              @PathVariable String id) {
        String owner = SessionId.require(session, null);
        manager.get(owner, id); // 404 for a missing job or someone else's
        String key = JobStorage.keyOf(owner);

        List<StoredFile> stored = storage.listFiles(key, id);
        List<FileView> views = stored.stream()
                .map(f -> new FileView(f.path(), f.name(), f.size(), f.modifiedAt().toString(),
                        urlFor(new Target(Kind.FILE, key, id, f.path()))))
                .toList();
        String zip = stored.isEmpty() ? null : urlFor(new Target(Kind.ZIP, key, id, ""));
        return new JobFilesView(views, zip, stored.stream().mapToLong(StoredFile::size).sum());
    }

    /** Removes a finished job and every file it produced. */
    @DeleteMapping("/jobs/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestHeader(name = SESSION_HEADER, required = false) String session,
                       @PathVariable String id) {
        String owner = SessionId.require(session, null);
        manager.delete(owner, id); // refuses a job that has not finished
        storage.deleteJob(JobStorage.keyOf(owner), id);
    }

    /**
     * Serves what a signed link allows. Needs no header: the link is the permission.
     *
     * <p>The ZIP is written straight to the response, and then there is no entity to return. Spring picks
     * the writer for a {@code StreamingResponseBody} by the declared return type, so one behind a wildcard is
     * refused; writing directly also has no async timeout to cut a large ZIP short.
     */
    @GetMapping("/files/{token}")
    public ResponseEntity<?> download(@PathVariable String token, HttpServletResponse response)
            throws IOException {
        DownloadLinks.Verification check = links.verifyDetailed(token);
        if (check.expired()) {
            throw new NextubeException(ReasonCode.LINK_EXPIRED);
        }
        Target target = check.target().orElseThrow(() -> new NextubeException(ReasonCode.FILE_NOT_FOUND));

        if (target.kind() == Kind.FILE) {
            Path file = storage.resolveFile(target.ownerKey(), target.jobId(), target.path())
                    .orElseThrow(() -> new NextubeException(ReasonCode.FILE_NOT_FOUND));
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .header("Content-Disposition", ContentDispositions.attachment(file.getFileName().toString()))
                    .header("X-Content-Type-Options", "nosniff")
                    .header("Cache-Control", "private, no-store")
                    .body(new FileSystemResource(file)); // Spring answers Range requests for a Resource
        }

        if (storage.listFiles(target.ownerKey(), target.jobId()).isEmpty()) {
            throw new NextubeException(ReasonCode.FILE_NOT_FOUND);
        }
        response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        response.setHeader("Content-Disposition",
                ContentDispositions.attachment("nextube-" + target.jobId() + ".zip"));
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "private, no-store");
        ZipStreamer.write(storage, target.ownerKey(), target.jobId(), response.getOutputStream());
        return null; // already written
    }

    private String urlFor(Target target) {
        return "/api/files/" + links.sign(target);
    }
}
