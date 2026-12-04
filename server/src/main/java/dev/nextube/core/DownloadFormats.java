package dev.nextube.core;

import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Quality, audio and rate-limit helpers. Pure functions. */
public final class DownloadFormats {

    public static final List<String> QUALITIES = List.of("best", "1080p", "720p", "480p", "360p");
    public static final List<String> AUDIO_FORMATS = List.of("mp3", "m4a");

    private static final Map<String, Integer> HEIGHTS =
            Map.of("1080p", 1080, "720p", 720, "480p", 480, "360p", 360);
    private static final Pattern SPEED = Pattern.compile("^\\s*(\\d+(?:\\.\\d+)?)\\s*([KkMm]?)\\s*$");

    private DownloadFormats() {
    }

    /** yt-dlp {@code -f} selector for a quality; audio-only ignores the quality. */
    public static String formatSelector(String quality, boolean audioOnly) {
        if (audioOnly) {
            return "bestaudio/best";
        }
        if ("best".equals(quality)) {
            return "bv*+ba/b";
        }
        Integer height = HEIGHTS.get(quality);
        if (height == null) {
            throw new IllegalArgumentException("Unknown quality: " + quality);
        }
        return "bv*[height<=" + height + "]+ba/b[height<=" + height + "]";
    }

    /**
     * {@code "2M" -> 2097152} bytes per second, {@code "500K" -> 512000}; blank means no limit.
     *
     * @throws IllegalArgumentException when the text is not a number with an optional K or M unit
     */
    public static OptionalLong parseSpeedLimit(String text) {
        if (text == null || text.isBlank()) {
            return OptionalLong.empty();
        }
        Matcher match = SPEED.matcher(text);
        if (!match.matches()) {
            throw new IllegalArgumentException("Invalid speed limit: '" + text + "' (use e.g. 500K or 2M)");
        }
        double number = Double.parseDouble(match.group(1));
        long factor = switch (match.group(2).toUpperCase(java.util.Locale.ROOT)) {
            case "K" -> 1024L;
            case "M" -> 1024L * 1024L;
            default -> 1L;
        };
        long value = (long) (number * factor);
        return value > 0 ? OptionalLong.of(value) : OptionalLong.empty();
    }

    /** Short text for job cards, e.g. {@code "1080p · MP4 · EN subs"} or {@code "Audio · MP3"}. */
    public static String formatLabel(String quality, boolean audioOnly, String audioFormat,
                                     List<String> subtitleLangs) {
        if (audioOnly) {
            return "Audio · " + audioFormat.toUpperCase(java.util.Locale.ROOT);
        }
        StringBuilder label = new StringBuilder("best".equals(quality) ? "Best quality" : quality);
        label.append(" · MP4");
        if (subtitleLangs != null && !subtitleLangs.isEmpty()) {
            label.append(" · ")
                    .append(String.join(" ", subtitleLangs.stream().limit(3)
                            .map(l -> l.toUpperCase(java.util.Locale.ROOT)).toList()))
                    .append(" subs");
        }
        return label.toString();
    }
}
