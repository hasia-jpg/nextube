package dev.nextube.code;

/** What happened for one video in a code job. The codes appear in {@code index.csv}. */
public enum CodeStatus {
    /** A block of code was found and saved. */
    CODE_FOUND("code_found"),
    /** No code, but the description was saved so nothing is lost. */
    DESCRIPTION_ONLY("description_only"),
    /** No code and no description. */
    NOTHING_FOUND("nothing_found"),
    UNAVAILABLE("unavailable"),
    AGE_RESTRICTED("age_restricted"),
    BLOCKED("blocked"),
    SKIPPED("skipped"),
    ERROR("error");

    private final String code;

    CodeStatus(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }

    /** True when something was written for the video. */
    public boolean madeFiles() {
        return this == CODE_FOUND || this == DESCRIPTION_ONLY;
    }
}
