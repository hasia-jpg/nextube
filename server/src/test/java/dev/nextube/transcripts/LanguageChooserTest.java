package dev.nextube.transcripts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class LanguageChooserTest {

    private static final List<String> EN = List.of("en", "en-US");

    private static Optional<LanguageChooser.Choice> pick(List<String> prio, boolean any, List<String> manual,
                                                         List<String> auto, String videoLang) {
        return LanguageChooser.choose(prio, any, manual, auto, videoLang);
    }

    @Test
    void aWrittenCaptionBeatsAnAutomaticOneInTheSameLanguage() {
        LanguageChooser.Choice c = pick(EN, false, List.of("en", "fr"), List.of("en-orig"), "en").orElseThrow();
        assertEquals(new LanguageChooser.Choice("en", false), c);
    }

    @Test
    void aWrittenCaptionInAnyPriorityLanguageBeatsAutomaticInTheFirst() {
        LanguageChooser.Choice c = pick(List.of("en", "de"), false, List.of("de"), List.of("en-orig"), "en").orElseThrow();
        assertEquals(new LanguageChooser.Choice("de", false), c);
    }

    @Test
    void regionalVariantsMatchBothWays() {
        assertEquals("en-GB", pick(List.of("en"), false, List.of("en-GB"), List.of(), null).orElseThrow().key());
        assertEquals("en", pick(List.of("en-US"), false, List.of("en"), List.of(), null).orElseThrow().key());
        assertEquals("en", pick(List.of("en"), false, List.of("en-GB", "en-US", "en"), List.of(), null).orElseThrow().key(),
                "an exact match wins over a variant");
        assertEquals("en-US", pick(List.of("en-US"), false, List.of("en-GB", "en-US", "en"), List.of(), null).orElseThrow().key());
        assertEquals("en-GB", pick(List.of("en"), false, List.of("en-US", "en-GB"), List.of(), null).orElseThrow().key(),
                "with no exact match the first key in sorted order is used, so the result never depends on map order");
    }

    @Test
    void automaticCaptionsUseTheOriginalTrackNotTranslations() {
        // a Spanish video: yt-dlp also lists a machine translation into English under "en"
        List<String> auto = List.of("en", "es-orig", "es", "fr");
        assertTrue(pick(EN, false, List.of(), auto, "es").isEmpty(), "English would be a translation");
        LanguageChooser.Choice c = pick(List.of("es"), false, List.of(), auto, "es").orElseThrow();
        assertEquals(new LanguageChooser.Choice("es-orig", true), c);
    }

    @Test
    void withoutAnOrigTrackTheVideoLanguageIsUsed() {
        LanguageChooser.Choice c = pick(EN, false, List.of(), List.of("de", "en", "fr"), "en").orElseThrow();
        assertEquals(new LanguageChooser.Choice("en", true), c);
        assertTrue(pick(EN, false, List.of(), List.of("de", "en", "fr"), null).isEmpty());
    }

    @Test
    void anyLanguageFallsBackToWrittenThenOriginalAutomatic() {
        assertEquals(new LanguageChooser.Choice("ja", false),
                pick(EN, true, List.of("ja", "ko"), List.of("ja-orig"), null).orElseThrow(), "first written caption, sorted");
        assertEquals("ko", pick(EN, true, List.of("ja", "ko"), List.of(), "ko").orElseThrow().key(),
                "the video's own language first");
        assertEquals(new LanguageChooser.Choice("ja-orig", true),
                pick(EN, true, List.of(), List.of("en", "ja-orig"), "ja").orElseThrow());
    }

    @Test
    void noAnyLanguageMeansNothingWhenThePriorityListMisses() {
        assertTrue(pick(EN, false, List.of("ja"), List.of("ja-orig"), "ja").isEmpty());
    }

    @Test
    void liveChatAndBlankKeysAreNeverCaptions() {
        assertTrue(pick(EN, true, java.util.Arrays.asList("live_chat", " ", null), List.of(), null).isEmpty());
    }

    @Test
    void emptyEverythingIsEmpty() {
        assertTrue(pick(List.of(), true, List.of(), List.of(), null).isEmpty());
        assertTrue(pick(EN, true, null, null, null).isEmpty());
    }

    @Test
    void statusCodes() {
        assertEquals("no_transcript", TranscriptStatus.NO_TRANSCRIPT.code());
        assertEquals("age_restricted", TranscriptStatus.AGE_RESTRICTED.code());
        assertTrue(TranscriptStatus.CACHED.hasTranscript());
        assertTrue(!TranscriptStatus.BLOCKED.hasTranscript());
    }
}
