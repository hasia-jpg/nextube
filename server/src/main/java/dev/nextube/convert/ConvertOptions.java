package dev.nextube.convert;

import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import java.util.List;
import java.util.Locale;

/**
 * What a person asks of a convert job.
 *
 * @param audioKbps    bitrate for MP3 and M4A, and for the sound of MP4 and WebM
 * @param videoQuality "high", "balanced" or "compact": how much detail MP4 and WebM keep
 */
public record ConvertOptions(ConvertFormat format, int audioKbps, String videoQuality) {

    public static final List<Integer> AUDIO_KBPS = List.of(96, 128, 160, 192, 256, 320);
    public static final List<String> VIDEO_QUALITIES = List.of("high", "balanced", "compact");
    public static final int MAX_FILES = 50;

    public static ConvertOptions defaults() {
        return new ConvertOptions(ConvertFormat.MP3, 192, "balanced");
    }

    /**
     * Null means the default. A bitrate that is not on the list is moved to the nearest one that is.
     *
     * @throws NextubeException {@link ReasonCode#INVALID_OPTIONS}
     */
    public static ConvertOptions of(String format, Integer audioKbps, String videoQuality) {
        ConvertOptions d = defaults();
        ConvertFormat chosen = format == null || format.isBlank()
                ? d.format()
                : ConvertFormat.parse(format).orElseThrow(() -> new NextubeException(ReasonCode.INVALID_OPTIONS,
                        "format must be mp3, m4a, mp4 or webm"));
        String quality = d.videoQuality();
        if (videoQuality != null && !videoQuality.isBlank()) {
            quality = videoQuality.strip().toLowerCase(Locale.ROOT);
            if (!VIDEO_QUALITIES.contains(quality)) {
                throw new NextubeException(ReasonCode.INVALID_OPTIONS,
                        "videoQuality must be high, balanced or compact");
            }
        }
        return new ConvertOptions(chosen, audioKbps == null ? d.audioKbps() : nearest(audioKbps), quality);
    }

    private static int nearest(int wanted) {
        int best = AUDIO_KBPS.get(0);
        for (int kbps : AUDIO_KBPS) {
            if (Math.abs(kbps - wanted) < Math.abs(best - wanted)) {
                best = kbps;
            }
        }
        return best;
    }

    /** A short description for the queue, like {@code Convert · MP3 192k} or {@code Convert · MP4 balanced}. */
    public String label() {
        return "Convert · " + format.name() + " " + (format.audioOnly() ? audioKbps + "k" : videoQuality);
    }
}
