package dev.nextube.code;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The text of one video that may hold code, from yt-dlp's JSON.
 *
 * @param pinnedComment    the pinned comment's text, or null
 * @param uploaderComments the uploader's other comments, best first (at most {@value #MAX_UPLOADER_COMMENTS})
 */
public record VideoSource(String title, String description, String pinnedComment, List<String> uploaderComments,
                          int durationSeconds) {

    static final int MAX_UPLOADER_COMMENTS = 10;

    public VideoSource {
        uploaderComments = List.copyOf(uploaderComments);
    }

    public static VideoSource fromMap(Map<?, ?> data) {
        String pinned = null;
        List<String> uploader = new ArrayList<>();
        if (data.get("comments") instanceof List<?> comments) {
            for (Object item : comments) {
                if (!(item instanceof Map<?, ?> comment) || !(comment.get("text") instanceof String text)
                        || text.isBlank()) {
                    continue;
                }
                if (Boolean.TRUE.equals(comment.get("is_pinned")) && pinned == null) {
                    pinned = text;
                } else if (Boolean.TRUE.equals(comment.get("author_is_uploader"))
                        && uploader.size() < MAX_UPLOADER_COMMENTS) {
                    uploader.add(text);
                }
            }
        }
        return new VideoSource(data.get("title") instanceof String t ? t : null,
                data.get("description") instanceof String d ? d : null, pinned, uploader,
                data.get("duration") instanceof Number n ? n.intValue() : 0);
    }
}
