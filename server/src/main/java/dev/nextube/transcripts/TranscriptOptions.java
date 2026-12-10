package dev.nextube.transcripts;

import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a person asks of a transcript job. The server fixes the limits (a floor on the delay between videos,
 * a cap on retries), so the "advanced" settings can never be used to hammer YouTube.
 *
 * @param delayMillis pause between two videos that needed the network
 * @param retries     extra attempts per video after a temporary failure
 */
public record TranscriptOptions(Set<TranscriptFormat> formats, List<String> languages, boolean anyLanguage,
                                boolean timestamps, boolean combine, int delayMillis, int retries) {

    public static final int MIN_DELAY_MILLIS = 250;
    public static final int MAX_DELAY_MILLIS = 10_000;
    public static final int MAX_RETRIES = 5;
    public static final int MAX_LANGUAGES = 10;

    private static final Pattern LANGUAGE = Pattern.compile("[A-Za-z]{2,3}(?:-[A-Za-z0-9]{2,8}){0,2}");

    public TranscriptOptions {
        formats = Set.copyOf(formats);
        languages = List.copyOf(languages);
    }

    public static TranscriptOptions defaults() {
        return new TranscriptOptions(Set.of(TranscriptFormat.MD), List.of("en", "en-US"), false, true, true, 350, 3);
    }

    /**
     * Builds options from what the browser sent; null means "use the default". Bad formats or language codes
     * are rejected; delay and retries are clamped into the allowed range.
     *
     * @throws NextubeException {@link ReasonCode#INVALID_OPTIONS}
     */
    public static TranscriptOptions of(List<String> formatNames, List<String> languageCodes, Boolean anyLanguage,
                                       Boolean timestamps, Boolean combine, Integer delayMillis, Integer retries) {
        TranscriptOptions d = defaults();

        Set<TranscriptFormat> formats = EnumSet.noneOf(TranscriptFormat.class);
        if (formatNames == null || formatNames.isEmpty()) {
            formats.addAll(d.formats());
        } else {
            for (String name : formatNames) {
                formats.add(TranscriptFormat.parse(name).orElseThrow(() -> new NextubeException(
                        ReasonCode.INVALID_OPTIONS, "formats must be from txt, md, json, srt, vtt")));
            }
        }

        List<String> languages = new ArrayList<>();
        if (languageCodes == null || languageCodes.isEmpty()) {
            languages.addAll(d.languages());
        } else {
            if (languageCodes.size() > MAX_LANGUAGES) {
                throw new NextubeException(ReasonCode.INVALID_OPTIONS, "at most " + MAX_LANGUAGES + " languages");
            }
            for (String code : languageCodes) {
                String trimmed = code == null ? "" : code.strip();
                if (!LANGUAGE.matcher(trimmed).matches()) {
                    throw new NextubeException(ReasonCode.INVALID_OPTIONS, "not a language code");
                }
                if (!languages.contains(trimmed)) {
                    languages.add(trimmed);
                }
            }
        }

        int delay = delayMillis == null ? d.delayMillis() : delayMillis;
        int retry = retries == null ? d.retries() : retries;
        return new TranscriptOptions(formats, languages, anyLanguage != null && anyLanguage,
                timestamps == null ? d.timestamps() : timestamps,
                combine == null ? d.combine() : combine,
                Math.max(MIN_DELAY_MILLIS, Math.min(MAX_DELAY_MILLIS, delay)),
                Math.max(0, Math.min(MAX_RETRIES, retry)));
    }
}
