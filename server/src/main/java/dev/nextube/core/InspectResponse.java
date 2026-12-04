package dev.nextube.core;

import java.util.List;

/** What the Download screen shows after a link is pasted, before any job is created. */
public record InspectResponse(
        String kind,
        String url,
        String title,
        String channel,
        String thumbnail,
        int itemCount,
        boolean truncated,
        List<VideoItem> items) {

    public InspectResponse {
        items = items == null ? List.of() : List.copyOf(items);
    }
}
