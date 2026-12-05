package dev.nextube.core;

import java.util.Optional;

/**
 * One progress report from yt-dlp, read from a line printed by {@link #TEMPLATE}. Fields that yt-dlp
 * does not know print as {@code NA} and are null here.
 *
 * @param status        {@code downloading} or {@code finished}
 * @param downloaded    bytes received for the current file
 * @param total         exact size of the current file, if known
 * @param estimated     estimated size when the exact size is not known (streamed formats)
 * @param speed         bytes per second
 * @param eta           seconds left for the current file
 * @param playlistIndex position of the current item (1-based); null for a single video
 * @param itemCount     number of items in this run; null for a single video
 */
public record ProgressLine(String status, Double downloaded, Double total, Double estimated,
                           Double speed, Double eta, Integer playlistIndex, Integer itemCount) {

    private static final String PREFIX = "NXT|";

    /** Value for yt-dlp's {@code --progress-template}; together with {@code --newline}. */
    public static final String TEMPLATE = "download:" + PREFIX
            + "%(progress.status)s|%(progress.downloaded_bytes)s|%(progress.total_bytes)s|"
            + "%(progress.total_bytes_estimate)s|%(progress.speed)s|%(progress.eta)s|"
            + "%(info.playlist_index)s|%(info.n_entries)s";

    private static final int FIELDS = 8;

    /** Empty when the line is ordinary yt-dlp output (or damaged) rather than one of ours. */
    public static Optional<ProgressLine> parse(String line) {
        if (line == null) {
            return Optional.empty();
        }
        String text = line.strip();
        if (!text.startsWith(PREFIX)) {
            return Optional.empty();
        }
        String[] parts = text.substring(PREFIX.length()).split("\\|", -1);
        if (parts.length != FIELDS) {
            return Optional.empty();
        }
        try {
            Double index = number(parts[6]);
            Double count = number(parts[7]);
            return Optional.of(new ProgressLine(parts[0], number(parts[1]), number(parts[2]),
                    number(parts[3]), number(parts[4]), number(parts[5]),
                    index == null ? null : index.intValue(), count == null ? null : count.intValue()));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static Double number(String text) {
        String value = text.strip();
        if (value.isEmpty() || value.equals("NA") || value.equals("None")) {
            return null;
        }
        return Double.valueOf(value);
    }

    /** Progress of the whole run from 0 to 99.9; 100 is reserved for "the job finished". */
    public double overallPercent() {
        double size = total != null && total > 0 ? total : (estimated != null ? estimated : 0);
        double done = downloaded != null ? downloaded : 0;
        double fraction = size > 0 ? Math.min(done / size, 1.0) : 0.0;
        int index = playlistIndex != null && playlistIndex >= 1 ? playlistIndex : 1;
        int count = itemCount != null && itemCount >= 1 ? itemCount : 1;
        return Math.min(((index - 1) + fraction) / count * 100.0, 99.9);
    }

    public String speedText() {
        return Formatting.speed(speed);
    }

    public String etaText() {
        return Formatting.eta(eta);
    }
}
