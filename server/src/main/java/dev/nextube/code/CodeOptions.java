package dev.nextube.code;

import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import dev.nextube.transcripts.TranscriptOptions;

/**
 * What a person asks of a code job. Delay and retries share the transcript job's limits, so no setting can
 * be used to hammer YouTube.
 *
 * @param language       null to detect the language of each block
 * @param searchComments also read the pinned and uploader comments (slower, and one more request per video)
 * @param minCodeLines   a block needs at least this many lines of code to count (1 to 20)
 * @param downloadRepos  also save the linked public GitHub repositories as ZIP files (off unless asked)
 * @param readScreen     when a video's text has no code, look for it in the picture (off unless asked: it downloads
 *                       the video)
 */
public record CodeOptions(CodeLanguage language, boolean wrapInClass, boolean searchComments, int minCodeLines,
                          int delayMillis, int retries, boolean downloadRepos, boolean readScreen) {

    public static final int MAX_MIN_LINES = 20;
    public static final int MAX_VIDEOS = 200;
    /** Reading the picture downloads and decodes the whole video, so far fewer fit in one job. */
    public static final int MAX_SCREEN_VIDEOS = 10;

    public static CodeOptions defaults() {
        return new CodeOptions(null, true, true, 2, 350, 3, false, false);
    }

    /** Null means the default. {@code language} may be "auto". @throws NextubeException {@code invalid_options} */
    public static CodeOptions of(String language, Boolean wrapInClass, Boolean searchComments, Integer minCodeLines,
                                 Integer delayMillis, Integer retries) {
        return of(language, wrapInClass, searchComments, minCodeLines, delayMillis, retries, null, null);
    }

    public static CodeOptions of(String language, Boolean wrapInClass, Boolean searchComments, Integer minCodeLines,
                                 Integer delayMillis, Integer retries, Boolean downloadRepos,
                                 Boolean readScreen) {
        CodeOptions d = defaults();
        CodeLanguage chosen = null;
        if (language != null && !language.isBlank() && !language.strip().equalsIgnoreCase("auto")) {
            chosen = CodeLanguage.parse(language).orElseThrow(() -> new NextubeException(
                    ReasonCode.INVALID_OPTIONS, "language must be auto, java, python, javascript or c++"));
        }
        int delay = delayMillis == null ? d.delayMillis() : delayMillis;
        int retry = retries == null ? d.retries() : retries;
        int lines = minCodeLines == null ? d.minCodeLines() : minCodeLines;
        return new CodeOptions(chosen, wrapInClass == null || wrapInClass,
                searchComments == null || searchComments,
                Math.max(1, Math.min(MAX_MIN_LINES, lines)),
                Math.max(TranscriptOptions.MIN_DELAY_MILLIS, Math.min(TranscriptOptions.MAX_DELAY_MILLIS, delay)),
                Math.max(0, Math.min(TranscriptOptions.MAX_RETRIES, retry)),
                downloadRepos != null && downloadRepos, readScreen != null && readScreen);
    }

    CodeExtractor.Options extractorOptions() {
        return new CodeExtractor.Options(language, wrapInClass, searchComments, minCodeLines);
    }
}
