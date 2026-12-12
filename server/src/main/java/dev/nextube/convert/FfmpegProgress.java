package dev.nextube.convert;

import java.util.OptionalDouble;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads ffmpeg's output while a file is converted: the {@code Duration:} line it prints about the input,
 * then the {@code out_time_us=} lines of {@code -progress}. Feed it every line; it says how far along the
 * file is. One instance per file.
 */
public final class FfmpegProgress {

    private static final Pattern DURATION =
            Pattern.compile("Duration:\\s*(\\d+):(\\d{2}):(\\d{2})(?:\\.(\\d+))?");
    private static final Pattern OUT_TIME = Pattern.compile("^out_time_us=(\\d+)\\s*$");
    private static final Pattern SPEED = Pattern.compile("^speed=\\s*([\\d.]+)x\\s*$");

    private double durationSeconds;
    private String speed = "";

    /** @return the file's percent done (0 to 100), when this line says so and the length is known */
    public OptionalDouble feed(String line) {
        Matcher d = DURATION.matcher(line);
        if (durationSeconds <= 0 && d.find()) {
            double fraction = d.group(4) == null ? 0 : Double.parseDouble("0." + d.group(4));
            durationSeconds = Long.parseLong(d.group(1)) * 3600.0 + Long.parseLong(d.group(2)) * 60.0
                    + Long.parseLong(d.group(3)) + fraction;
            return OptionalDouble.empty();
        }
        Matcher s = SPEED.matcher(line);
        if (s.matches()) {
            speed = s.group(1) + "x";
            return OptionalDouble.empty();
        }
        if (line.strip().equals("progress=end")) {
            return OptionalDouble.of(100);
        }
        Matcher t = OUT_TIME.matcher(line);
        if (t.matches() && durationSeconds > 0) {
            double done = Long.parseLong(t.group(1)) / 1_000_000.0;
            return OptionalDouble.of(Math.max(0, Math.min(99.9, done * 100.0 / durationSeconds)));
        }
        return OptionalDouble.empty();
    }

    /** ffmpeg's own speed figure, like {@code 3.2x}; empty until it has reported one. */
    public String speed() {
        return speed;
    }
}
