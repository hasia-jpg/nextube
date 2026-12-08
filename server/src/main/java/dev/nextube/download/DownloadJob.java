package dev.nextube.download;

import dev.nextube.core.DownloadOptions;

/**
 * @param url     the link the person gave; checked again by the runner
 * @param title   used for the folder name; may be null
 * @param options what to download
 * @param owner   the anonymous session id the job belongs to (null in tests)
 * @param jobId   the job's id (null in tests); together with {@code owner} it locates the job's folder
 */
public record DownloadJob(String url, String title, DownloadOptions options, String owner, String jobId) {

    public DownloadJob(String url, String title, DownloadOptions options) {
        this(url, title, options, null, null);
    }
}
