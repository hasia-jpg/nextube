package dev.nextube.code;

import dev.nextube.transcripts.TranscriptIndex;
import java.util.List;

/** The {@code index.csv} of a code job: one row per video, whatever happened to it. */
public final class CodeIndex {

    private CodeIndex() {
    }

    /**
     * @param source  where the code came from ("Description", "Pinned comment", ...), or null
     * @param language the code's language label, or null
     * @param file    the code file (or description.txt) inside the job's files, or null
     * @param repos   GitHub repositories found for the video
     * @param detail  a short note (a failure, or that there are several files), or null
     */
    public record Entry(String videoId, String title, CodeStatus status, String source, String language, String file,
                        List<String> repos, String detail) {
    }

    public static String csv(List<Entry> entries) {
        StringBuilder out = new StringBuilder("video_id,title,status,source,language,file,github_repos,detail\r\n");
        for (Entry e : entries) {
            out.append(TranscriptIndex.cell(e.videoId())).append(',').append(TranscriptIndex.cell(e.title())).append(',')
                    .append(e.status().code()).append(',').append(TranscriptIndex.cell(e.source())).append(',')
                    .append(TranscriptIndex.cell(e.language())).append(',').append(TranscriptIndex.cell(e.file()))
                    .append(',').append(TranscriptIndex.cell(String.join(" ", e.repos()))).append(',')
                    .append(TranscriptIndex.cell(e.detail())).append("\r\n");
        }
        return out.toString();
    }
}
