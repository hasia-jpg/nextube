package dev.nextube.transcripts;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class TranscriptIndexTest {

    @Test
    void writesOneRowPerVideo() {
        String csv = TranscriptIndex.csv(List.of(
                new TranscriptIndex.Entry("aaaaaaaaaaa", "Plain title", TranscriptStatus.OK, "en", 120, "01 Plain title.md", null),
                new TranscriptIndex.Entry("bbbbbbbbbbb", "Has, comma and \"quote\"", TranscriptStatus.NO_TRANSCRIPT, null, 0, null,
                        "No captions in en")));
        assertEquals("video_id,title,status,language,words,file,detail\r\n"
                + "aaaaaaaaaaa,Plain title,ok,en,120,01 Plain title.md,\r\n"
                + "bbbbbbbbbbb,\"Has, comma and \"\"quote\"\"\",no_transcript,,0,,No captions in en\r\n", csv);
    }

    @Test
    void spreadsheetFormulasAreDefused() {
        assertEquals("'=HYPERLINK(\"x\")".replace("\"", "\"\""), TranscriptIndex.cell("=HYPERLINK(\"x\")").replaceAll("^\"|\"$", ""));
        assertEquals("'+1", TranscriptIndex.cell("+1"));
        assertEquals("'-2", TranscriptIndex.cell("-2"));
        assertEquals("'@SUM", TranscriptIndex.cell("@SUM"));
        assertEquals("fine=ok", TranscriptIndex.cell("fine=ok"));
        assertEquals("", TranscriptIndex.cell(null));
    }

    @Test
    void newlinesStayInsideTheirCell() {
        assertEquals("\"a\nb\"", TranscriptIndex.cell("a\nb"));
    }
}
