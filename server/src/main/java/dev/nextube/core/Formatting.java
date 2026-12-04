package dev.nextube.core;

/** Display helpers shared with the frontend contract. */
public final class Formatting {

    private Formatting() {
    }

    /** {@code 65 -> "1:05"}, {@code 3725 -> "1:02:05"}, unknown -> {@code "--:--"}. */
    public static String duration(Number seconds) {
        if (seconds == null) {
            return "--:--";
        }
        long total = seconds.longValue();
        long hours = total / 3600;
        long minutes = (total % 3600) / 60;
        long secs = total % 60;
        return hours > 0
                ? String.format("%d:%02d:%02d", hours, minutes, secs)
                : String.format("%d:%02d", minutes, secs);
    }

    /** yt-dlp gives {@code YYYYMMDD}; the UI wants {@code YYYY-MM-DD}. Anything else becomes empty. */
    public static String uploadDate(String value) {
        if (value != null && value.length() == 8 && value.chars().allMatch(Character::isDigit)) {
            return value.substring(0, 4) + "-" + value.substring(4, 6) + "-" + value.substring(6);
        }
        return "";
    }

    public static String thumbnailFor(String videoId) {
        return "https://i.ytimg.com/vi/" + videoId + "/mqdefault.jpg";
    }

    /** {@code 1536 -> "1.5 KiB"}, {@code 512 -> "512 B"}, unknown or zero -> {@code "--"}. */
    public static String size(Number bytes) {
        if (bytes == null || bytes.doubleValue() == 0) {
            return "--";
        }
        double value = bytes.doubleValue();
        String[] units = {"B", "KiB", "MiB", "GiB"};
        for (int i = 0; i < units.length; i++) {
            if (value < 1024 || i == units.length - 1) {
                return i == 0
                        ? String.format(java.util.Locale.ROOT, "%.0f B", value)
                        : String.format(java.util.Locale.ROOT, "%.1f %s", value, units[i]);
            }
            value /= 1024;
        }
        return "--";
    }

    /** {@code 1 MiB/s -> "1.0 MiB/s"}, unknown or zero -> {@code "--"}. */
    public static String speed(Number bytesPerSecond) {
        return bytesPerSecond == null || bytesPerSecond.doubleValue() == 0
                ? "--" : size(bytesPerSecond) + "/s";
    }

    /** {@code 75 -> "01:15"}, {@code 3700 -> "1:01:40"}, unknown -> {@code "--"}. */
    public static String eta(Number seconds) {
        if (seconds == null) {
            return "--";
        }
        long total = seconds.longValue();
        long hours = total / 3600;
        long minutes = (total % 3600) / 60;
        long secs = total % 60;
        return hours > 0
                ? String.format("%d:%02d:%02d", hours, minutes, secs)
                : String.format("%02d:%02d", minutes, secs);
    }

    private static final java.util.regex.Pattern UNSAFE =
            java.util.regex.Pattern.compile("[\\\\/:*?\"<>|\\x00-\\x1f]");

    /** A folder or file name that is safe on every platform: no separators, no reserved characters. */
    public static String safeName(String text, String fallback) {
        String cleaned = trimDotsAndSpaces(UNSAFE.matcher(text == null ? "" : text).replaceAll(""));
        cleaned = cleaned.replaceAll("(?U)\\s+", " ");
        if (cleaned.codePointCount(0, cleaned.length()) > 80) {
            cleaned = cleaned.substring(0, cleaned.offsetByCodePoints(0, 80));
        }
        cleaned = trimDotsAndSpaces(cleaned);
        return cleaned.isEmpty() ? fallback : cleaned;
    }

    private static String trimDotsAndSpaces(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && (value.charAt(start) == ' ' || value.charAt(start) == '.')) {
            start++;
        }
        while (end > start && (value.charAt(end - 1) == ' ' || value.charAt(end - 1) == '.')) {
            end--;
        }
        return value.substring(start, end);
    }
}
