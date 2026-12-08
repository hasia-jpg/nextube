package dev.nextube.storage;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Writes all of a job's finished files as one ZIP straight to the response, with no temporary file.
 * Media is already compressed, so the entries are stored without compression; that also keeps it fast.
 */
public final class ZipStreamer {

    private ZipStreamer() {
    }

    /**
     * @param out the response stream; it is flushed but not closed
     * @return the number of files written
     */
    public static int write(JobStorage storage, String ownerKey, String jobId, OutputStream out)
            throws IOException {
        ZipOutputStream zip = new ZipOutputStream(out);
        zip.setLevel(Deflater.NO_COMPRESSION);
        int written = 0;
        for (StoredFile file : storage.listFiles(ownerKey, jobId)) {
            // resolve again: it refuses anything that is not a plain file inside the job's folder
            Path path = storage.resolveFile(ownerKey, jobId, file.path()).orElse(null);
            if (path == null) {
                continue;
            }
            ZipEntry entry = new ZipEntry(file.path());
            entry.setTime(file.modifiedAt().toEpochMilli());
            try {
                zip.putNextEntry(entry);
                Files.copy(path, zip);
                zip.closeEntry();
                written++;
            } catch (NoSuchFileException e) {
                // removed by the clean-up while the ZIP was being written: leave it out
                zip.closeEntry();
            }
        }
        zip.finish();
        zip.flush();
        return written;
    }
}
