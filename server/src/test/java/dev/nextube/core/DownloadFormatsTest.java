package dev.nextube.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

/** Ported from reference/python-server/tests/test_urls_formats.py (FormatTests, UtilTests). */
class DownloadFormatsTest {

    @Test
    void selectors() {
        assertEquals("bv*+ba/b", DownloadFormats.formatSelector("best", false));
        assertEquals("bv*[height<=720]+ba/b[height<=720]", DownloadFormats.formatSelector("720p", false));
        assertEquals("bestaudio/best", DownloadFormats.formatSelector("1080p", true));
        assertThrows(IllegalArgumentException.class, () -> DownloadFormats.formatSelector("4k", false));
    }

    @Test
    void speedLimit() {
        assertEquals(OptionalLong.empty(), DownloadFormats.parseSpeedLimit(null));
        assertEquals(OptionalLong.empty(), DownloadFormats.parseSpeedLimit("  "));
        assertEquals(OptionalLong.of(500 * 1024), DownloadFormats.parseSpeedLimit("500K"));
        assertEquals(OptionalLong.of(2 * 1024 * 1024), DownloadFormats.parseSpeedLimit("2M"));
        assertEquals(OptionalLong.of((long) (1.5 * 1024 * 1024)), DownloadFormats.parseSpeedLimit("1.5m"));
        for (String bad : List.of("fast", "2G", "-1M", "M")) {
            assertThrows(IllegalArgumentException.class, () -> DownloadFormats.parseSpeedLimit(bad), bad);
        }
    }

    @Test
    void labels() {
        assertEquals("1080p · MP4 · EN subs", DownloadFormats.formatLabel("1080p", false, "mp3", List.of("en")));
        assertEquals("Best quality · MP4", DownloadFormats.formatLabel("best", false, "mp3", List.of()));
        assertEquals("Audio · M4A", DownloadFormats.formatLabel("720p", true, "m4a", List.of("en")));
        assertEquals("720p · MP4 · EN ES FR subs",
                DownloadFormats.formatLabel("720p", false, "mp3", List.of("en", "es", "fr", "de")));
    }

    @Test
    void sizesSpeedsAndEtas() {
        assertEquals("512 B", Formatting.size(512));
        assertEquals("1.5 KiB", Formatting.size(1536));
        assertEquals("184.2 MiB", Formatting.size(184.2 * 1024 * 1024));
        assertEquals("--", Formatting.size(null));
        assertEquals("1.0 MiB/s", Formatting.speed(1024 * 1024));
        assertEquals("--", Formatting.speed(null));
        assertEquals("01:15", Formatting.eta(75));
        assertEquals("1:01:40", Formatting.eta(3700));
        assertEquals("--", Formatting.eta(null));
    }

    @Test
    void safeNames() {
        assertEquals("Bro Code JavaOOP Part 1", Formatting.safeName("Bro Code: Java/OOP? \"Part 1\"", "untitled"));
        assertEquals("untitled", Formatting.safeName("   ...  ", "untitled"));
        assertEquals("etcpasswd", Formatting.safeName("../../etc/passwd", "untitled"));
        assertEquals("a b", Formatting.safeName("a \t  b", "untitled"));
        assertEquals("Nextube", Formatting.safeName(null, "Nextube"));
        assertTrue(Formatting.safeName("x".repeat(500), "untitled").length() <= 80);
    }
}
