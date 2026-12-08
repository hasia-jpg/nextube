package dev.nextube.core;

/**
 * What one download job may fetch. Open access means anyone can queue anything, so these keep a single
 * job from filling the disk or running for hours. A value of 0 (or less) means no limit.
 *
 * @param maxItems           videos fetched by one job; yt-dlp stops after this many
 * @param maxFileSizeBytes   size of a single file
 * @param maxDurationSeconds length of a single video; live streams (which never end) are skipped too
 * @param maxJobBytes        everything one job has written, checked while it runs
 */
public record DownloadLimits(int maxItems, long maxFileSizeBytes, int maxDurationSeconds, long maxJobBytes) {

    public static DownloadLimits unlimited() {
        return new DownloadLimits(0, 0, 0, 0);
    }
}
