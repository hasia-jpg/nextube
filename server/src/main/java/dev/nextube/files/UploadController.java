package dev.nextube.files;

import dev.nextube.api.ClientLimits;
import dev.nextube.convert.ConvertOptions;
import dev.nextube.core.DownloadLimits;
import dev.nextube.core.DownloadOptions;
import dev.nextube.core.Formatting;
import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import dev.nextube.core.SessionId;
import dev.nextube.jobs.JobManager;
import dev.nextube.jobs.JobView;
import dev.nextube.jobs.JobsController;
import dev.nextube.storage.JobStorage;
import dev.nextube.storage.StorageQuota;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Takes an audio or video file from the person's own computer, so it can be converted (FR-31).
 *
 * <p>The file becomes a finished job. That way everything a finished job already has (picking it on the
 * Convert screen, the storage limits, the 24 hour clean-up, deleting it) works for it as well.
 */
@RestController
public class UploadController {

    /** Room is checked again each time this much has arrived, so parallel uploads cannot fill the disk. */
    private static final long CHECK_ROOM_EVERY = 64L * 1024 * 1024;

    private final JobManager manager;
    private final JobStorage storage;
    private final StorageQuota quota;
    private final ClientLimits limits;
    private final long maxBytes;

    public UploadController(JobManager manager, JobStorage storage, StorageQuota quota, ClientLimits limits,
                            DownloadLimits downloadLimits) {
        this.manager = manager;
        this.storage = storage;
        this.quota = quota;
        this.limits = limits;
        this.maxBytes = downloadLimits.maxFileSizeBytes() > 0 ? downloadLimits.maxFileSizeBytes() : Long.MAX_VALUE;
    }

    /** The request body is the file itself (not a form), so it goes to disk without being held in memory. */
    @PostMapping("/api/uploads")
    @ResponseStatus(HttpStatus.CREATED)
    public JobView upload(@RequestHeader(name = JobsController.SESSION_HEADER, required = false) String session,
                          @RequestParam String name, HttpServletRequest http) throws IOException {
        String owner = SessionId.require(session, null);
        limits.checkCreate(http);
        if (!ConvertOptions.isMedia(name)) {
            throw new NextubeException(ReasonCode.INVALID_OPTIONS, "Only audio and video files can be converted.");
        }
        if (http.getContentLengthLong() > maxBytes) {
            throw tooLarge();
        }
        String ownerKey = JobStorage.keyOf(owner);
        String id = JobManager.newId();
        int dot = name.lastIndexOf('.');
        String title = Formatting.safeName(name.substring(0, dot), "file");
        Path file = storage.filesDir(ownerKey, id).resolve(title + name.substring(dot).toLowerCase(Locale.ROOT));
        try {
            Files.createDirectories(file.getParent());
            long size = receive(http.getInputStream(), file, ownerKey);
            return manager.addFinished(owner, id, new JobManager.NewJob("", title, "Upload",
                    DownloadOptions.defaults(), Formatting.size(size), ""));
        } catch (IOException | RuntimeException e) {
            storage.deleteJob(ownerKey, id); // half a file is of no use
            throw e;
        }
    }

    private long receive(InputStream in, Path file, String ownerKey) throws IOException {
        long size = 0;
        long nextCheck = 0;
        byte[] buffer = new byte[64 * 1024];
        try (OutputStream out = Files.newOutputStream(file)) {
            for (int n = in.read(buffer); n >= 0; n = in.read(buffer)) {
                size += n;
                if (size > maxBytes) {
                    throw tooLarge();
                }
                if (size >= nextCheck) {
                    quota.checkRoom(ownerKey);
                    nextCheck = size + CHECK_ROOM_EVERY;
                }
                out.write(buffer, 0, n);
            }
        }
        if (size == 0) {
            throw new NextubeException(ReasonCode.INVALID_OPTIONS, "This file is empty.");
        }
        return size;
    }

    private NextubeException tooLarge() {
        return new NextubeException(ReasonCode.LIMIT_REACHED,
                "This file is too large. The limit is " + Formatting.size(maxBytes) + ".");
    }
}
