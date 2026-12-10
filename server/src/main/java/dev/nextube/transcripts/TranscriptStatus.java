package dev.nextube.transcripts;

/**
 * What happened for one video. The codes are the ones the Python transcript tool wrote to its index, so
 * results stay comparable.
 */
public enum TranscriptStatus {
    OK("ok"),
    /** Already fetched earlier in the same job, so it was not fetched again. */
    CACHED("cached"),
    /** The owner turned captions off. */
    DISABLED("disabled"),
    /** Captions are on but none exist in an allowed language (or none at all). */
    NO_TRANSCRIPT("no_transcript"),
    UNAVAILABLE("unavailable"),
    AGE_RESTRICTED("age_restricted"),
    /** YouTube is refusing our requests for now. */
    BLOCKED("blocked"),
    /** Not attempted, for example after the job stopped because of a block. */
    SKIPPED("skipped"),
    ERROR("error");

    private final String code;

    TranscriptStatus(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }

    /** True when the video has a transcript to hand over. */
    public boolean hasTranscript() {
        return this == OK || this == CACHED;
    }
}
