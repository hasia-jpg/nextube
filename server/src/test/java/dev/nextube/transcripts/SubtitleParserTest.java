package dev.nextube.transcripts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SubtitleParserTest {

    /** What yt-dlp writes for YouTube automatic captions: rolling two-line cues, inline word timing. */
    private static final String AUTO = String.join("\n",
            "WEBVTT", "Kind: captions", "Language: en", "",
            "00:00:00.160 --> 00:00:03.270 align:start position:0%",
            "hello<00:00:00.640><c> and</c><00:00:00.799><c> welcome</c>", "",
            "00:00:03.270 --> 00:00:03.280 align:start position:0%",
            "hello and welcome", "",
            "00:00:03.280 --> 00:00:05.670 align:start position:0%",
            "hello and welcome",
            "to the<00:00:04.000><c> course</c>", "",
            "00:00:05.670 --> 00:00:05.680 align:start position:0%",
            "to the course", "",
            "00:00:05.680 --> 00:00:08.000 align:start position:0%",
            "to the course",
            "today we&#39;ll build</c>", "");

    @Test
    void rollingAutoCaptionsKeepEachLineOnce() {
        List<Cue> cues = SubtitleParser.parse(AUTO);
        assertEquals(3, cues.size());
        assertEquals("hello and welcome", cues.get(0).text());
        assertEquals(0.16, cues.get(0).start(), 0.0001);
        assertEquals("to the course", cues.get(1).text());
        assertEquals(3.28, cues.get(1).start(), 0.0001);
        assertEquals("today we'll build", cues.get(2).text());
        assertEquals(5.68, cues.get(2).start(), 0.0001);
        assertEquals(8.0, cues.get(2).end(), 0.0001);
    }

    @Test
    void writtenCaptionsKeepARepeatedLine() {
        String vtt = String.join("\n", "WEBVTT", "",
                "1", "00:00:01.000 --> 00:00:02.000", "No.", "",
                "2", "00:00:02.500 --> 00:00:03.500", "No.", "",
                "NOTE a comment block", "00:00:09.000 --> 00:00:09.500 is only a note", "",
                "3", "00:00:04.000 --> 00:00:06.000", "- Hi there", "- Hello", "");
        List<Cue> cues = SubtitleParser.parse(vtt);
        assertEquals(3, cues.size(), "the NOTE block holds no cue text, so it adds nothing");
        assertEquals("No.", cues.get(0).text());
        assertEquals("No.", cues.get(1).text());
        assertEquals("- Hi there - Hello", cues.get(cues.size() - 1).text());
    }

    @Test
    void readsSrtWithCommasAndHours() {
        String srt = "1\r\n00:00:01,500 --> 00:00:03,000\r\nFirst\r\n\r\n2\r\n01:02:03,004 --> 01:02:05,000\r\nSecond\r\nline\r\n";
        List<Cue> cues = SubtitleParser.parse(srt);
        assertEquals(2, cues.size());
        assertEquals(1.5, cues.get(0).start(), 0.0001);
        assertEquals(3723.004, cues.get(1).start(), 0.0001);
        assertEquals("Second line", cues.get(1).text());
    }

    @Test
    void decodesEntitiesAndStripsTagsAndSpaces() {
        String vtt = "WEBVTT\n\n00:00:01.000 --> 00:00:02.000\n<v Speaker>Tom &amp; Jerry &lt;3&nbsp;&#x41;&#66;  <i>ok</i>\n";
        assertEquals("Tom & Jerry <3 AB ok", SubtitleParser.parse(vtt).get(0).text());
    }

    @Test
    void fixesOverlapsAndEmptyDurations() {
        String vtt = "WEBVTT\n\n"
                + "00:00:01.000 --> 00:00:09.000\nA\n\n"
                + "00:00:03.000 --> 00:00:03.000\nB\n\n"
                + "00:00:05.000 --> 00:00:04.000\nC\n";
        List<Cue> cues = SubtitleParser.parse(vtt);
        assertEquals(3.0, cues.get(0).end(), 0.0001, "A is cut where B starts");
        assertEquals(5.0, cues.get(1).end(), 0.0001, "B had no length, so it runs to C");
        assertEquals(6.0, cues.get(2).end(), 0.0001, "C was backwards, last cue gets one second");
    }

    @Test
    void sortsCuesByStartTime() {
        String vtt = "WEBVTT\n\n00:00:05.000 --> 00:00:06.000\nlater\n\n00:00:01.000 --> 00:00:02.000\nearlier\n";
        assertEquals("earlier", SubtitleParser.parse(vtt).get(0).text());
    }

    @Test
    void emptyAndGarbageGiveNoCues() {
        assertTrue(SubtitleParser.parse(null).isEmpty());
        assertTrue(SubtitleParser.parse("").isEmpty());
        assertTrue(SubtitleParser.parse("WEBVTT\n\n").isEmpty());
        assertTrue(SubtitleParser.parse("<html>not subtitles</html>").isEmpty());
        assertTrue(SubtitleParser.parse("WEBVTT\n\n00:00:01.000 --> 00:00:02.000\n<c></c>\n").isEmpty());
        assertTrue(SubtitleParser.parse("WEBVTT\n\nxx:yy --> zz\ntext\n").isEmpty());
    }

    @Test
    void secondsHandlesTheTimeShapes() {
        assertEquals(62.5, SubtitleParser.seconds("01:02.5"), 0.0001);
        assertEquals(62.05, SubtitleParser.seconds("01:02,05"), 0.0001);
        assertEquals(3600.0, SubtitleParser.seconds("1:00:00"), 0.0001);
        assertEquals(null, SubtitleParser.seconds("1:2"));
    }
}
