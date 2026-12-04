package dev.nextube.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class YoutubeUrlsTest {

    private static final String VID = "dQw4w9WgXcQ";
    private static final String PL = "PLZPZq0r_RZOOkUQbat8LyQii36cJf2SWQ";

    private static YoutubeUrl ok(String raw) {
        Optional<YoutubeUrl> result = YoutubeUrls.classify(raw);
        assertTrue(result.isPresent(), "expected a YouTube link: " + raw);
        return result.get();
    }

    @Test
    void videoForms() {
        for (String raw : List.of(
                "https://www.youtube.com/watch?v=" + VID,
                "youtube.com/watch?v=" + VID + "&t=30s",
                "https://youtu.be/" + VID + "?si=abc",
                "https://www.youtube.com/shorts/" + VID,
                "https://www.youtube.com/live/" + VID,
                "https://www.youtube.com/embed/" + VID,
                "HTTPS://WWW.YOUTUBE.COM/watch?v=" + VID,
                VID)) {
            YoutubeUrl url = ok(raw);
            assertEquals(YoutubeUrl.Kind.VIDEO, url.kind(), raw);
            assertEquals(VID, url.id(), raw);
            assertEquals("https://www.youtube.com/watch?v=" + VID, url.url(), raw);
        }
    }

    @Test
    void playlistForms() {
        for (String raw : List.of(
                "https://www.youtube.com/playlist?list=" + PL,
                "https://www.youtube.com/watch?v=" + VID + "&list=" + PL,
                "https://youtu.be/" + VID + "?list=" + PL)) {
            YoutubeUrl url = ok(raw);
            assertEquals(YoutubeUrl.Kind.PLAYLIST, url.kind(), raw);
            assertEquals(PL, url.id(), raw);
            assertEquals("https://www.youtube.com/playlist?list=" + PL, url.url(), raw);
        }
    }

    @Test
    void mixListIsSingleVideo() {
        assertEquals(YoutubeUrl.Kind.VIDEO,
                ok("https://www.youtube.com/watch?v=" + VID + "&list=RDdQw4w9WgXcQ").kind());
    }

    @Test
    void channelForms() {
        assertEquals(YoutubeUrl.Kind.CHANNEL, ok("https://www.youtube.com/@BroCodez").kind());
        assertEquals("https://www.youtube.com/@BroCodez", ok("https://www.youtube.com/@BroCodez/videos").url());
        assertEquals("@BroCodez", ok("@BroCodez").id());
        String channelId = "UC" + "a".repeat(22);
        YoutubeUrl byId = ok("https://www.youtube.com/channel/" + channelId);
        assertEquals(channelId, byId.id());
        assertEquals("https://www.youtube.com/channel/" + channelId, byId.url());
        assertEquals(YoutubeUrl.Kind.CHANNEL, ok("https://www.youtube.com/c/BroCode").kind());
        assertEquals("https://www.youtube.com/user/BroCode", ok("https://www.youtube.com/user/BroCode").url());
    }

    @Test
    void rejectsOtherHostsAndJunk() {
        List<String> bad = List.of(
                "", "   ",
                "https://example.com/watch?v=" + VID,
                "https://youtube.com.evil.com/watch?v=" + VID,
                "https://youtube.com@evil.com/watch?v=" + VID,
                "https://user@www.youtube.com/watch?v=" + VID,
                "http://localhost:8080/",
                "http://127.0.0.1/",
                "ftp://youtube.com/watch?v=" + VID,
                "file:///etc/passwd",
                "javascript:alert(1)",
                "https://www.youtube.com:8443/watch?v=" + VID,
                "https://www.youtube.com/",
                "https://www.youtube.com/watch?v=short",
                "https://www.youtube.com/playlist",
                "not a url at all");
        for (String raw : bad) {
            assertTrue(YoutubeUrls.classify(raw).isEmpty(), "should be rejected: " + raw);
        }
        assertTrue(YoutubeUrls.classify(null).isEmpty());
        assertTrue(YoutubeUrls.classify("https://www.youtube.com/watch?v=" + VID + "&x=" + "a".repeat(3000)).isEmpty());
    }

    @Test
    void channelTabs() {
        String base = "https://www.youtube.com/@BroCodez/videos";
        assertEquals("https://www.youtube.com/@BroCodez", YoutubeUrls.stripChannelTab(base));
        assertEquals("https://www.youtube.com/@BroCodez", YoutubeUrls.stripChannelTab(base + "/"));
        assertEquals("https://www.youtube.com/@BroCodez", YoutubeUrls.stripChannelTab("https://www.youtube.com/@BroCodez"));

        List<ChannelTab> plain = YoutubeUrls.channelTabUrls(base, false, false);
        assertEquals(1, plain.size());
        assertEquals("videos", plain.get(0).name());

        List<ChannelTab> all = YoutubeUrls.channelTabUrls(base, true, true);
        assertEquals(List.of("videos", "shorts", "streams"), all.stream().map(ChannelTab::name).toList());
        assertEquals("https://www.youtube.com/@BroCodez/shorts", all.get(1).url());
        assertEquals("https://www.youtube.com/@BroCodez/streams", all.get(2).url());
    }
}
