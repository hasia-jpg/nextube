package dev.nextube.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Port of the progress hook in reference/python-server/nextube_core/downloader.py. */
class ProgressLineTest {

    @Test
    void parsesAFullLine() {
        ProgressLine p = ProgressLine.parse("NXT|downloading|524288|1048576|NA|1048576.5|30|2|4").orElseThrow();
        assertEquals("downloading", p.status());
        assertEquals(524288.0, p.downloaded());
        assertEquals(1048576.0, p.total());
        assertNull(p.estimated());
        assertEquals(2, (int) p.playlistIndex());
        assertEquals(4, (int) p.itemCount());
        assertEquals("1.0 MiB/s", p.speedText());
        assertEquals("00:30", p.etaText());
    }

    @Test
    void singleVideoHasNoPlaylistFields() {
        ProgressLine p = ProgressLine.parse("NXT|downloading|50|100|NA|NA|NA|NA|NA").orElseThrow();
        assertNull(p.playlistIndex());
        assertNull(p.itemCount());
        assertEquals(50.0, p.overallPercent());
        assertEquals("--", p.speedText());
        assertEquals("--", p.etaText());
    }

    @Test
    void ordinaryOutputIsNotProgress() {
        assertFalse(ProgressLine.parse("[download] Destination: x.mp4").isPresent());
        assertFalse(ProgressLine.parse("").isPresent());
        assertFalse(ProgressLine.parse(null).isPresent());
        assertFalse(ProgressLine.parse("NXT|downloading|1|2").isPresent());          // too few fields
        assertFalse(ProgressLine.parse("NXT|downloading|x|2|NA|NA|NA|1|1").isPresent()); // not a number
    }

    @Test
    void toleratesSurroundingWhitespace() {
        assertTrue(ProgressLine.parse("  NXT|downloading|1|2|NA|NA|NA|1|1\r").isPresent());
    }

    @Test
    void overallPercentSpansTheWholePlaylist() {
        // item 2 of 4, half done: (1 + 0.5) / 4 = 37.5 %
        assertEquals(37.5, ProgressLine.parse("NXT|downloading|50|100|NA|NA|NA|2|4").orElseThrow().overallPercent());
    }

    @Test
    void usesTheEstimateWhenTheSizeIsUnknown() {
        assertEquals(25.0, ProgressLine.parse("NXT|downloading|25|NA|100|NA|NA|NA|NA").orElseThrow().overallPercent());
    }

    @Test
    void unknownSizeCountsAsNoProgressForThatItem() {
        assertEquals(50.0, ProgressLine.parse("NXT|downloading|999|NA|NA|NA|NA|2|2").orElseThrow().overallPercent());
    }

    @Test
    void neverReachesOneHundredBeforeTheJobEnds() {
        assertEquals(99.9, ProgressLine.parse("NXT|downloading|100|100|NA|NA|NA|3|3").orElseThrow().overallPercent());
        assertEquals(99.9, ProgressLine.parse("NXT|downloading|500|100|NA|NA|NA|NA|NA").orElseThrow().overallPercent());
    }
}
