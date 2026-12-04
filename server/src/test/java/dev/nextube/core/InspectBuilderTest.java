package dev.nextube.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class InspectBuilderTest {

    private static final YoutubeUrl PLAYLIST = YoutubeUrls.classify(
            "https://www.youtube.com/playlist?list=PLZPZq0r_RZOOkUQbat8LyQii36cJf2SWQ").orElseThrow();
    private static final YoutubeUrl CHANNEL = YoutubeUrls.classify("https://www.youtube.com/@BroCodez").orElseThrow();
    private static final YoutubeUrl VIDEO = YoutubeUrls.classify("dQw4w9WgXcQ").orElseThrow();

    private static Map<String, Object> entry(String id, String title, Object duration) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("title", title);
        m.put("duration", duration);
        return m;
    }

    private static Map<String, Object> tab(String title, String channel, List<Object> entries) {
        Map<String, Object> m = new HashMap<>();
        m.put("title", title);
        m.put("channel", channel);
        m.put("entries", entries);
        return m;
    }

    @Test
    void singleVideoReportsCaptionsAndNormalisedFields() {
        Map<String, Object> data = new HashMap<>();
        data.put("id", "dQw4w9WgXcQ");
        data.put("title", "Never Gonna Give You Up");
        data.put("uploader", "Rick Astley");
        data.put("duration", 213.0);
        data.put("upload_date", "20091025");
        data.put("subtitles", Map.of());
        data.put("automatic_captions", Map.of("en", List.of()));

        InspectResponse r = InspectBuilder.video(VIDEO, data, Set.of());
        assertEquals("video", r.kind());
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", r.url());
        assertEquals("Rick Astley", r.channel());
        assertEquals(1, r.itemCount());
        VideoItem item = r.items().get(0);
        assertEquals("3:33", item.duration());
        assertEquals("2009-10-25", item.publishedAt());
        assertEquals(Boolean.TRUE, item.hasCaptions());
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/mqdefault.jpg", r.thumbnail());
    }

    @Test
    void videoWithoutCaptions() {
        Map<String, Object> data = new HashMap<>();
        data.put("id", "dQw4w9WgXcQ");
        data.put("title", "t");
        data.put("subtitles", Map.of());
        data.put("automatic_captions", Map.of());
        assertEquals(Boolean.FALSE, InspectBuilder.video(VIDEO, data, Set.of()).items().get(0).hasCaptions());
    }

    @Test
    void playlistWithArchiveAndTruncation() {
        List<Object> entries = new ArrayList<>();
        entries.add(entry("aaaaaaaaaaa", "One", 65));
        entries.add(null); // unreadable entry
        entries.add(entry("bbbbbbbbbbb", "Two", 3725));
        entries.add(entry("bbbbbbbbbbb", "Two again", 10)); // duplicate id
        entries.add(entry("ccccccccccc", "Three", null));

        InspectBuilder builder = new InspectBuilder(PLAYLIST, 2, Set.of("aaaaaaaaaaa"));
        builder.addTab("videos", tab("Java Course", "Bro Code", entries), true);
        InspectResponse r = builder.build();

        assertEquals("playlist", r.kind());
        assertEquals("Java Course", r.title());
        assertEquals("Bro Code", r.channel());
        assertEquals(2, r.itemCount());
        assertTrue(r.truncated());
        assertEquals(List.of("aaaaaaaaaaa", "bbbbbbbbbbb"), r.items().stream().map(VideoItem::id).toList());
        assertEquals(List.of(1, 2), r.items().stream().map(VideoItem::index).toList());
        assertTrue(r.items().get(0).alreadyDownloaded());
        assertFalse(r.items().get(1).alreadyDownloaded());
        assertEquals("1:05", r.items().get(0).duration());
        assertEquals("1:02:05", r.items().get(1).duration());
        assertNull(r.items().get(0).hasCaptions());
    }

    @Test
    void unknownDurationAndMissingTitle() {
        List<Object> entries = new ArrayList<>();
        Map<String, Object> bare = new HashMap<>();
        bare.put("id", "aaaaaaaaaaa");
        entries.add(bare);
        InspectBuilder builder = new InspectBuilder(PLAYLIST, 10, Set.of());
        builder.addTab("videos", tab("List", "Chan", entries), true);
        VideoItem item = builder.build().items().get(0);
        assertEquals("Untitled", item.title());
        assertEquals("--:--", item.duration());
    }

    @Test
    void channelTabsMergeAndFlagShortsAndStreams() {
        InspectBuilder builder = new InspectBuilder(CHANNEL, 500, Set.of());
        builder.addTab("videos", tab("Bro Code - Videos", "Bro Code",
                new ArrayList<>(List.of(entry("aaaaaaaaaaa", "Lesson", 600)))), true);
        builder.addTab("shorts", tab("Bro Code - Shorts", "Bro Code",
                new ArrayList<>(List.of(entry("bbbbbbbbbbb", "Short", 30), entry("aaaaaaaaaaa", "Dup", 5)))), false);
        builder.addTab("streams", tab("Bro Code - Live", "Bro Code",
                new ArrayList<>(List.of(entry("ccccccccccc", "Stream", null)))), false);
        InspectResponse r = builder.build();

        assertEquals("channel", r.kind());
        assertEquals("Bro Code", r.title()); // " - Videos" removed
        assertEquals(3, r.itemCount());
        assertFalse(r.items().get(0).isShort());
        assertTrue(r.items().get(1).isShort());
        assertTrue(r.items().get(2).isLive());
        assertFalse(r.truncated());
    }

    @Test
    void liveVideosShowLive() {
        Map<String, Object> live = entry("aaaaaaaaaaa", "Now", 100);
        live.put("live_status", "is_live");
        InspectBuilder builder = new InspectBuilder(PLAYLIST, 10, Set.of());
        builder.addTab("videos", tab("L", "C", new ArrayList<>(List.of(live))), true);
        VideoItem item = builder.build().items().get(0);
        assertEquals("LIVE", item.duration());
        assertTrue(item.isLive());
    }

    @Test
    void emptyPlaylistFails() {
        InspectBuilder builder = new InspectBuilder(PLAYLIST, 10, Set.of());
        builder.addTab("videos", tab("Empty", "C", new ArrayList<>()), true);
        NextubeException e = assertThrows(NextubeException.class, builder::build);
        assertEquals(ReasonCode.NO_VIDEOS, e.reason());
    }
}
