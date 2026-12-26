package dev.nextube.code;

/** Where a piece of code was found, in the order the extractor looks. */
public enum CodeSource {
    DESCRIPTION("Description"),
    PINNED_COMMENT("Pinned comment"),
    UPLOADER_COMMENT("Uploader comment"),
    SCREEN("On screen (Beta)");

    private final String label;

    CodeSource(String label) {
        this.label = label;
    }

    /** The wording the screen and the index use. */
    public String label() {
        return label;
    }
}
