package dev.nextube.transcripts;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The parts of yt-dlp's JSON for one video that transcripts need.
 *
 * @param language the video's own language, or null when unknown
 */
public record VideoInfo(String id, String title, String language, List<String> manualKeys, List<String> autoKeys) {

    public VideoInfo {
        manualKeys = List.copyOf(manualKeys);
        autoKeys = List.copyOf(autoKeys);
    }

    /** Reads yt-dlp's {@code --dump-json} output once it has been parsed into maps and lists. */
    public static VideoInfo fromMap(Map<?, ?> data) {
        return new VideoInfo(text(data.get("id")), text(data.get("title")), text(data.get("language")),
                keys(data.get("subtitles")), keys(data.get("automatic_captions")));
    }

    /** True when the video has no caption track of any kind. */
    public boolean hasNoCaptions() {
        return manualKeys.stream().noneMatch(k -> !k.equals("live_chat")) && autoKeys.isEmpty();
    }

    private static List<String> keys(Object value) {
        List<String> out = new ArrayList<>();
        if (value instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                // a language with an empty list of formats is no caption at all
                boolean usable = !(entry.getValue() instanceof List<?> formats) || !formats.isEmpty();
                if (entry.getKey() != null && usable) {
                    out.add(entry.getKey().toString());
                }
            }
        }
        return out;
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }
}
