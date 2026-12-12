package dev.nextube.transcripts;

import java.util.List;

/** The {@code index.csv} that goes with a transcript job: one row per video, whatever happened to it. */
public final class TranscriptIndex {

    private TranscriptIndex() {
    }

    /**
     * @param file   the transcript's file name inside the job, or null when there is none
     * @param detail a short plain-language note for a failure, or null
     */
    public record Entry(String videoId, String title, TranscriptStatus status, String language, int words,
                        String file, String detail) {
    }

    public static String csv(List<Entry> entries) {
        StringBuilder out = new StringBuilder("video_id,title,status,language,words,file,detail\r\n");
        for (Entry e : entries) {
            out.append(cell(e.videoId())).append(',').append(cell(e.title())).append(',')
                    .append(e.status().code()).append(',').append(cell(e.language())).append(',')
                    .append(e.words()).append(',').append(cell(e.file())).append(',').append(cell(e.detail()))
                    .append("\r\n");
        }
        return out.toString();
    }

    /**
     * One CSV cell. Quotes and commas are handled; and because the file is opened in spreadsheets, a value
     * that starts with {@code = + - @} (or a tab or return) gets a leading apostrophe so it is never run as a
     * formula (a video title is chosen by whoever uploaded the video).
     */
    public static String cell(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        String safe = "=+-@\t\r".indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
        if (safe.indexOf(',') >= 0 || safe.indexOf('"') >= 0 || safe.indexOf('\n') >= 0 || safe.indexOf('\r') >= 0) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }
}
