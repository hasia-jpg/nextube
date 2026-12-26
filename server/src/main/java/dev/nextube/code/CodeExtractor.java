package dev.nextube.code;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Finds the code a video's author shared: first in the description, then in the pinned comment, then in
 * the uploader's own comments. The first place that holds a block of code wins, and the result says which
 * place it was. When no place has code, the description is kept as a fallback so nothing is lost.
 */
public final class CodeExtractor {

    private CodeExtractor() {
    }

    /**
     * @param language       null to detect it from the code
     * @param wrapInClass    for Java, add a class (and a {@code main}) around loose methods or statements
     * @param searchComments also look in comments when the description holds no code
     * @param minCodeLines   a block needs at least this many code lines to count
     */
    public record Options(CodeLanguage language, boolean wrapInClass, boolean searchComments, int minCodeLines) {

        public static Options defaults() {
            return new Options(null, true, true, 2);
        }
    }

    /** The code that was found, ready to be written to {@code fileName}. */
    public record Extraction(CodeSource source, CodeLanguage language, String fileName, String code,
                             boolean wrapped) {

        /** What to write to disk, name to text: normally one file, one per class for Java that needs it. */
        public Map<String, String> files() {
            return language == CodeLanguage.JAVA ? JavaWrapper.split(fileName, code) : Map.of(fileName, code);
        }
    }

    /**
     * @param extraction          null when no code was found
     * @param githubRepos         repository links from the description and pinned comment
     * @param descriptionFallback the description, set only when no code was found and there is a description
     */
    public record VideoCode(Extraction extraction, List<String> githubRepos, String descriptionFallback) {
    }

    public static VideoCode extract(String description, String pinnedComment, List<String> uploaderComments,
                                    Options options) {
        Optional<Extraction> found = fromText(description, CodeSource.DESCRIPTION, options);
        if (found.isEmpty() && options.searchComments()) {
            found = fromText(pinnedComment, CodeSource.PINNED_COMMENT, options);
            if (found.isEmpty() && uploaderComments != null) {
                for (String comment : uploaderComments) {
                    found = fromText(comment, CodeSource.UPLOADER_COMMENT, options);
                    if (found.isPresent()) {
                        break;
                    }
                }
            }
        }
        List<String> repos = GitHubLinks.find(description, options.searchComments() ? pinnedComment : null);
        String fallback = found.isEmpty() && description != null && !description.isBlank() ? description : null;
        return new VideoCode(found.orElse(null), repos, fallback);
    }

    private static Optional<Extraction> fromText(String text, CodeSource source, Options options) {
        Optional<CodeFinder.Block> block = CodeFinder.best(text, options.language(), Math.max(1, options.minCodeLines()));
        if (block.isEmpty()) {
            return Optional.empty();
        }
        CodeLanguage language = options.language() != null
                ? options.language()
                : CodeFinder.detect(block.get().text()).orElse(null);
        if (language == null) {
            return Optional.empty(); // it looked like code but belongs to no language we know
        }
        String code = block.get().text();
        String name = language.defaultName();
        boolean wrapped = false;
        if (language == CodeLanguage.JAVA) {
            JavaWrapper.Result java = JavaWrapper.wrap(code, options.wrapInClass());
            code = java.code();
            name = java.className();
            wrapped = java.wrapped();
        }
        return Optional.of(new Extraction(source, language, name + "." + language.extension(),
                code.endsWith("\n") ? code : code + "\n", wrapped));
    }
}
