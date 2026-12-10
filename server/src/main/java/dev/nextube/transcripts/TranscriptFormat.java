package dev.nextube.transcripts;

import java.util.Locale;
import java.util.Optional;

/** The output formats a person can ask for. */
public enum TranscriptFormat {
    TXT("txt"),
    MD("md"),
    JSON("json"),
    SRT("srt"),
    VTT("vtt");

    private final String extension;

    TranscriptFormat(String extension) {
        this.extension = extension;
    }

    public String extension() {
        return extension;
    }

    /** {@code "md"}, {@code "MD"} and {@code " Md "} all give {@link #MD}; anything else is empty. */
    public static Optional<TranscriptFormat> parse(String name) {
        if (name == null) {
            return Optional.empty();
        }
        String wanted = name.strip().toLowerCase(Locale.ROOT);
        for (TranscriptFormat format : values()) {
            if (format.extension.equals(wanted)) {
                return Optional.of(format);
            }
        }
        return Optional.empty();
    }
}
