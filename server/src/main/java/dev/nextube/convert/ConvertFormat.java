package dev.nextube.convert;

import java.util.Locale;
import java.util.Optional;

/** What a file can be converted to. */
public enum ConvertFormat {
    MP3("mp3", true),
    M4A("m4a", true),
    MP4("mp4", false),
    WEBM("webm", false);

    private final String extension;
    private final boolean audioOnly;

    ConvertFormat(String extension, boolean audioOnly) {
        this.extension = extension;
        this.audioOnly = audioOnly;
    }

    public String extension() {
        return extension;
    }

    /** True for formats that keep only the sound. */
    public boolean audioOnly() {
        return audioOnly;
    }

    /** {@code "mp3"}, {@code "MP3"}, {@code "WebM"} and so on; empty for anything else. */
    public static Optional<ConvertFormat> parse(String name) {
        if (name == null) {
            return Optional.empty();
        }
        String wanted = name.strip().toLowerCase(Locale.ROOT);
        for (ConvertFormat format : values()) {
            if (format.extension.equals(wanted)) {
                return Optional.of(format);
            }
        }
        return Optional.empty();
    }
}
