package dev.nextube.core;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.regex.Pattern;

/**
 * What the user asked for in a download job. JSON names are the same as the frontend's, so nothing
 * changes there. Missing fields get the defaults below; invalid values throw a
 * {@link NextubeException} with {@link ReasonCode#INVALID_OPTIONS} (HTTP 400).
 *
 * <p>Components are boxed so that "not sent" can be told apart from "false"; after construction none
 * of them is null except the optional ones noted here.
 *
 * @param quality         best, 1080p, 720p, 480p or 360p
 * @param audioOnly       extract audio instead of keeping the video
 * @param audioFormat     mp3 or m4a (only used with audioOnly)
 * @param subtitleLangs   up to 10 language codes of 2 to 8 characters
 * @param includeAutoSubs also fetch auto-generated subtitles
 * @param embedChapters   write chapter markers into the file
 * @param embedTags       write the title, channel and other metadata into the file
 * @param speedLimit      e.g. 500K or 2M; null means no limit
 * @param retryPasses     1 to 10 passes over the items that failed
 * @param skipDownloaded  use the archive file to skip what was downloaded before
 * @param selectedIds     only these video ids (null means everything); at most 2000
 * @param rangeStart      first playlist position (1-based), may be null
 * @param rangeEnd        last playlist position, may be null; not before rangeStart
 * @param sinceDate       {@code YYYY-MM-DD}; only videos uploaded on or after it, may be null
 * @param includeShorts   include the Shorts tab of a channel
 * @param includeLive     include the live tab of a channel
 * @param embedCover      write the thumbnail into the file as cover art; follows embedTags when not sent
 */
public record DownloadOptions(
        String quality,
        Boolean audioOnly,
        String audioFormat,
        List<String> subtitleLangs,
        Boolean includeAutoSubs,
        Boolean embedChapters,
        Boolean embedTags,
        String speedLimit,
        Integer retryPasses,
        Boolean skipDownloaded,
        List<String> selectedIds,
        Integer rangeStart,
        Integer rangeEnd,
        String sinceDate,
        Boolean includeShorts,
        Boolean includeLive,
        Boolean embedCover) {

    public static final int MAX_SUBTITLE_LANGS = 10;
    public static final int MAX_SELECTED_IDS = 2000;

    private static final Pattern LANG = Pattern.compile("^[A-Za-z0-9_-]{2,8}$");
    /** Real YouTube ids are 11 characters; shorter ones are allowed so tests can use readable ids. */
    private static final Pattern VIDEO_ID = Pattern.compile("^[A-Za-z0-9_-]{1,32}$");
    private static final Pattern DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    public DownloadOptions {
        quality = quality == null ? "best" : quality;
        if (!DownloadFormats.QUALITIES.contains(quality)) {
            throw invalid("quality must be one of " + DownloadFormats.QUALITIES);
        }
        audioOnly = audioOnly != null && audioOnly;
        audioFormat = audioFormat == null ? "mp3" : audioFormat;
        if (!DownloadFormats.AUDIO_FORMATS.contains(audioFormat)) {
            throw invalid("audioFormat must be one of " + DownloadFormats.AUDIO_FORMATS);
        }
        subtitleLangs = subtitleLangs == null ? List.of() : List.copyOf(subtitleLangs);
        if (subtitleLangs.size() > MAX_SUBTITLE_LANGS) {
            throw invalid("subtitleLangs can have at most " + MAX_SUBTITLE_LANGS + " languages");
        }
        for (String lang : subtitleLangs) {
            if (lang == null || !LANG.matcher(lang).matches()) {
                throw invalid("Invalid language code: " + lang);
            }
        }
        includeAutoSubs = includeAutoSubs == null || includeAutoSubs;
        embedChapters = embedChapters != null && embedChapters;
        embedTags = embedTags != null && embedTags;
        embedCover = embedCover == null ? embedTags : embedCover;
        if (speedLimit != null && speedLimit.isBlank()) {
            speedLimit = null;
        }
        try {
            DownloadFormats.parseSpeedLimit(speedLimit);
        } catch (IllegalArgumentException e) {
            throw invalid(e.getMessage());
        }
        retryPasses = retryPasses == null ? 3 : retryPasses;
        if (retryPasses < 1 || retryPasses > 10) {
            throw invalid("retryPasses must be between 1 and 10");
        }
        skipDownloaded = skipDownloaded == null || skipDownloaded;
        if (selectedIds != null) {
            selectedIds = List.copyOf(selectedIds);
            if (selectedIds.size() > MAX_SELECTED_IDS) {
                throw invalid("selectedIds can have at most " + MAX_SELECTED_IDS + " items");
            }
            for (String id : selectedIds) {
                if (id == null || !VIDEO_ID.matcher(id).matches()) {
                    throw invalid("Invalid video id in selectedIds: " + id);
                }
            }
        }
        if (rangeStart != null && rangeStart < 1) {
            throw invalid("rangeStart must be at least 1");
        }
        if (rangeEnd != null && rangeEnd < 1) {
            throw invalid("rangeEnd must be at least 1");
        }
        if (rangeStart != null && rangeEnd != null && rangeEnd < rangeStart) {
            throw invalid("rangeEnd must be greater than or equal to rangeStart");
        }
        if (sinceDate != null && !isRealDate(sinceDate)) {
            throw invalid("sinceDate must be a date like 2026-03-07");
        }
        includeShorts = includeShorts != null && includeShorts;
        includeLive = includeLive != null && includeLive;
    }

    /** All defaults, the same as sending {@code {}}. */
    public static DownloadOptions defaults() {
        return new DownloadOptions(null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null);
    }

    /** Short text for job cards. */
    public String formatLabel() {
        return DownloadFormats.formatLabel(quality, audioOnly, audioFormat, subtitleLangs);
    }

    private static boolean isRealDate(String value) {
        if (!DATE.matcher(value).matches()) {
            return false;
        }
        try {
            LocalDate.parse(value);
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    private static NextubeException invalid(String message) {
        return new NextubeException(ReasonCode.INVALID_OPTIONS, message);
    }
}
