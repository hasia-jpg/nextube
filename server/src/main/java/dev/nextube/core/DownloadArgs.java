package dev.nextube.core;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;

/**
 * Turns {@link DownloadOptions} into yt-dlp command-line arguments (the Java counterpart of the Python
 * {@code build_ydl_opts}). Pure: it only builds a list; it never runs anything. The caller adds the
 * progress template, then {@code --} and the URL.
 *
 * <p>Every value is its own list element, so there is no shell and no quoting to get wrong.
 */
public final class DownloadArgs {

    private DownloadArgs() {
    }

    /** Where yt-dlp writes files, as an output template. */
    public static String outputTemplate(Path baseDir, String sourceName, YoutubeUrl.Kind kind,
                                        boolean audioOnly) {
        Path folder = baseDir.resolve(Formatting.safeName(sourceName, "Nextube"));
        if (audioOnly) {
            folder = folder.resolve("(audio)");
        }
        String name = kind == YoutubeUrl.Kind.VIDEO
                ? "%(title)s [%(id)s].%(ext)s"
                : "%(playlist_index)03d - %(title)s [%(id)s].%(ext)s";
        // A literal % in the folder path must be doubled for yt-dlp templates.
        return folder.toString().replace("%", "%%") + "/" + name;
    }

    /**
     * @param archiveFile file that remembers finished videos; used only when skipDownloaded is on
     * @param cookiesFile decrypted cookies for this job only, or null
     * @param proxy       proxy URL for this job, or null
     */
    public static List<String> build(DownloadOptions o, YoutubeUrl.Kind kind, String sourceName,
                                     Path baseDir, Path archiveFile, Path cookiesFile, String proxy) {
        return build(o, kind, sourceName, baseDir, archiveFile, cookiesFile, proxy, DownloadLimits.unlimited());
    }

    /** Same, with the server's limits on what one job may fetch added. */
    public static List<String> build(DownloadOptions o, YoutubeUrl.Kind kind, String sourceName,
                                     Path baseDir, Path archiveFile, Path cookiesFile, String proxy,
                                     DownloadLimits limits) {
        boolean audioOnly = o.audioOnly();
        boolean video = kind == YoutubeUrl.Kind.VIDEO;
        List<String> a = new ArrayList<>();

        a.add("-f");
        a.add(DownloadFormats.formatSelector(o.quality(), audioOnly));
        a.add("-o");
        a.add(outputTemplate(baseDir, sourceName, kind, audioOnly));
        a.add(video ? "--no-playlist" : "--yes-playlist");
        a.add("--continue");
        a.addAll(List.of("--retries", "10", "--fragment-retries", "10", "--concurrent-fragments", "2"));
        a.add("--no-abort-on-error");
        if (!video) {
            // Pause a few seconds between videos of a playlist or channel; hammering YouTube is what gets
            // an address blocked.
            a.addAll(List.of("--sleep-interval", "3", "--max-sleep-interval", "8"));
        }
        a.add("--windows-filenames");

        if (audioOnly) {
            a.addAll(List.of("-x", "--audio-format", o.audioFormat(), "--audio-quality", "192"));
        } else {
            a.addAll(List.of("--merge-output-format", "mp4"));
            if (!o.subtitleLangs().isEmpty()) {
                a.add("--write-subs");
                if (o.includeAutoSubs()) {
                    a.add("--write-auto-subs");
                }
                a.addAll(List.of("--sub-langs", String.join(",", o.subtitleLangs())));
                a.addAll(List.of("--convert-subs", "srt"));
            }
        }

        if (o.embedChapters()) {
            a.add("--embed-chapters");
        }
        if (o.embedTags()) {
            a.add("--embed-metadata");
        }
        if (o.embedCover()) {
            a.add("--embed-thumbnail");
        }

        OptionalLong limit = DownloadFormats.parseSpeedLimit(o.speedLimit());
        if (limit.isPresent()) {
            a.addAll(List.of("--limit-rate", Long.toString(limit.getAsLong())));
        }

        if (!video && (o.rangeStart() != null || o.rangeEnd() != null)) {
            int start = o.rangeStart() != null ? o.rangeStart() : 1;
            String end = o.rangeEnd() != null ? o.rangeEnd().toString() : "";
            a.addAll(List.of("--playlist-items", start + "-" + end));
        }

        // One --match-filters value: several flags would mean "any of", but every condition must hold.
        List<String> conditions = new ArrayList<>();
        if (o.selectedIds() != null && !o.selectedIds().isEmpty()) {
            // Ids are validated to [A-Za-z0-9_-], so they are safe inside a regular expression.
            conditions.add("id ~= \"^(?:" + String.join("|", o.selectedIds()) + ")$\"");
        }
        if (limits.maxDurationSeconds() > 0) {
            // "<=?" also accepts videos whose length is unknown; live streams never end, so skip them.
            conditions.add("duration <=? " + limits.maxDurationSeconds());
            conditions.add("!is_live");
        }
        if (!conditions.isEmpty()) {
            a.addAll(List.of("--match-filters", String.join(" & ", conditions)));
        }
        if (limits.maxItems() > 0) {
            a.addAll(List.of("--max-downloads", Integer.toString(limits.maxItems())));
        }
        if (limits.maxFileSizeBytes() > 0) {
            a.addAll(List.of("--max-filesize", Long.toString(limits.maxFileSizeBytes())));
        }
        if (o.sinceDate() != null) {
            a.addAll(List.of("--dateafter", o.sinceDate().replace("-", "")));
        }
        if (o.skipDownloaded() && archiveFile != null) {
            a.addAll(List.of("--download-archive", archiveFile.toString()));
        }
        if (cookiesFile != null) {
            a.addAll(List.of("--cookies", cookiesFile.toString()));
        }
        if (proxy != null && !proxy.isBlank()) {
            a.addAll(List.of("--proxy", proxy));
        }
        return List.copyOf(a);
    }
}
