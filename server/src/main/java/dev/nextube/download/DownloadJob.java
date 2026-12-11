package dev.nextube.download;

import dev.nextube.core.DownloadOptions;
import dev.nextube.transcripts.TranscriptRunner;

/**
 * @param url        the link the person gave; checked again by the runner
 * @param title      used for the folder name; may be null
 * @param options    what to download
 * @param owner      the anonymous session id the job belongs to (null in tests)
 * @param jobId      the job's id (null in tests); together with {@code owner} it locates the job's folder
 * @param transcript set for a transcript job (the videos and settings); null for a download job
 */
public record DownloadJob(String url, String title, DownloadOptions options, String owner, String jobId,
                          TranscriptRunner.TranscriptJob transcript) {

    public DownloadJob(String url, String title, DownloadOptions options, String owner, String jobId) {
        this(url, title, options, owner, jobId, null);
    }

    public DownloadJob(String url, String title, DownloadOptions options) {
        this(url, title, options, null, null, null);
    }
}
