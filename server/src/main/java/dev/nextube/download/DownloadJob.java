package dev.nextube.download;

import dev.nextube.code.CodeRunner;
import dev.nextube.convert.ConvertRunner;
import dev.nextube.core.DownloadOptions;
import dev.nextube.transcripts.TranscriptRunner;

/**
 * @param url        the link the person gave; checked again by the runner
 * @param title      used for the folder name; may be null
 * @param options    what to download
 * @param owner      the anonymous session id the job belongs to (null in tests)
 * @param jobId      the job's id (null in tests); together with {@code owner} it locates the job's folder
 * @param transcript set for a transcript job (the videos and settings); null otherwise
 * @param code       set for a code job; null otherwise
 * @param convert    set for a convert job; null otherwise (at most one of transcript, code and convert is set)
 */
public record DownloadJob(String url, String title, DownloadOptions options, String owner, String jobId,
                          TranscriptRunner.TranscriptJob transcript, CodeRunner.CodeJob code,
                          ConvertRunner.ConvertJob convert) {

    public DownloadJob(String url, String title, DownloadOptions options, String owner, String jobId,
                       TranscriptRunner.TranscriptJob transcript, CodeRunner.CodeJob code) {
        this(url, title, options, owner, jobId, transcript, code, null);
    }

    public DownloadJob(String url, String title, DownloadOptions options, String owner, String jobId,
                       TranscriptRunner.TranscriptJob transcript) {
        this(url, title, options, owner, jobId, transcript, null, null);
    }

    public DownloadJob(String url, String title, DownloadOptions options, String owner, String jobId) {
        this(url, title, options, owner, jobId, null, null, null);
    }

    public DownloadJob(String url, String title, DownloadOptions options) {
        this(url, title, options, null, null, null, null, null);
    }
}
