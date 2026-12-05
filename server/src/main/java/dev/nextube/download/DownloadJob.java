package dev.nextube.download;

import dev.nextube.core.DownloadOptions;

/**
 * @param url     the link the person gave; checked again by the runner
 * @param title   used for the folder name; may be null
 * @param options what to download
 */
public record DownloadJob(String url, String title, DownloadOptions options) {
}
