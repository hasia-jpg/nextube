package dev.nextube.core;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One video in an inspect preview. JSON names match {@code PlaylistVideoItem} in the frontend.
 * {@code hasCaptions} is null when it is unknown (playlist items need a per-video lookup).
 */
public record VideoItem(
        String id,
        int index,
        String title,
        String duration,
        String publishedAt,
        String sizeEstimate,
        Boolean hasCaptions,
        @JsonProperty("isShort") boolean isShort,
        @JsonProperty("isLive") boolean isLive,
        boolean alreadyDownloaded,
        String thumbnail) {
}
