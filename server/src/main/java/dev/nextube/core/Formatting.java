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
}
