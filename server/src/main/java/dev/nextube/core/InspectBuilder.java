package dev.nextube.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Builds an {@link InspectResponse} from yt-dlp's JSON. For channels, call {@link #addTab} once per
 * tab (videos, then optional shorts and streams); duplicates across tabs are dropped.
 */
public final class InspectBuilder {

    private static final String CHANNEL_TAB_SUFFIX = " - Videos";

    private final YoutubeUrl url;
    private final int maxItems;
    private final Set<String> archived;
    private final Set<String> seen = new HashSet<>();
    private final List<VideoItem> items = new ArrayList<>();
    private String title = "";
    private String channel = "";
    private boolean truncated;

    public InspectBuilder(YoutubeUrl url, int maxItems, Set<String> archivedIds) {
        this.url = url;
        this.maxItems = maxItems;
        this.archived = archivedIds == null ? Set.of() : archivedIds;
    }

    /** The first tab also supplies the title and channel name. */
    public void addTab(String tab, Map<?, ?> data, boolean first) {
        if (first) {
            channel = firstNonBlank(str(data, "channel"), str(data, "uploader"), "");
            String raw = firstNonBlank(str(data, "title"), channel, "Untitled");
            title = raw.endsWith(CHANNEL_TAB_SUFFIX)
                    ? raw.substring(0, raw.length() - CHANNEL_TAB_SUFFIX.length())
                    : raw;
        }
        if (!(data.get("entries") instanceof List<?> entries)) {
            return;
        }
        for (Object element : entries) {
            if (!(element instanceof Map<?, ?> entry)) {
                continue; // yt-dlp leaves nulls for entries it could not read
            }
            String id = idOf(entry);
            if (id == null || seen.contains(id)) {
                continue;
            }
            if (items.size() >= maxItems) {
                truncated = true;
                break;
            }
            seen.add(id);
            items.add(item(entry, id, items.size() + 1, tab, archived, null));
        }
    }

    public InspectResponse build() {
        if (items.isEmpty()) {
            throw new NextubeException(ReasonCode.NO_VIDEOS);
        }
        return new InspectResponse(kindName(url), url.url(), title, channel, items.get(0).thumbnail(),
                items.size(), truncated, items);
    }

    /** Preview of a single video, from yt-dlp's full (non-flat) JSON. */
    public static InspectResponse video(YoutubeUrl url, Map<?, ?> data, Set<String> archivedIds) {
        Set<String> archived = archivedIds == null ? Set.of() : archivedIds;
        String id = firstNonBlank(str(data, "id"), url.id());
        boolean hasCaptions = nonEmpty(data.get("subtitles")) || nonEmpty(data.get("automatic_captions"));
        VideoItem item = item(data, id, 1, "videos", archived, hasCaptions);
        return new InspectResponse("video", url.url(), firstNonBlank(str(data, "title"), "Untitled"),
                firstNonBlank(str(data, "channel"), str(data, "uploader"), ""),
                Formatting.thumbnailFor(id), 1, false, List.of(item));
    }

    private static VideoItem item(Map<?, ?> entry, String id, int index, String tab,
                                  Set<String> archived, Boolean hasCaptions) {
        String liveStatus = str(entry, "live_status");
        boolean live = "is_live".equals(liveStatus) || "is_upcoming".equals(liveStatus) || "streams".equals(tab);
        String duration = "is_live".equals(liveStatus)
                ? "LIVE"
                : Formatting.duration(entry.get("duration") instanceof Number n ? n : null);
        return new VideoItem(id, index, firstNonBlank(str(entry, "title"), "Untitled"), duration,
                Formatting.uploadDate(str(entry, "upload_date")), "", hasCaptions,
                "shorts".equals(tab), live, archived.contains(id), Formatting.thumbnailFor(id));
    }

    private static String kindName(YoutubeUrl url) {
        return url.kind().name().toLowerCase(Locale.ROOT);
    }

    private static String idOf(Map<?, ?> entry) {
        Object value = entry.get("id");
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value);
        return text.isEmpty() ? null : text;
    }

    private static boolean nonEmpty(Object value) {
        return (value instanceof Map<?, ?> m && !m.isEmpty()) || (value instanceof List<?> l && !l.isEmpty());
    }

    private static String str(Map<?, ?> map, String key) {
        return map.get(key) instanceof String s && !s.isBlank() ? s : null;
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }
}
