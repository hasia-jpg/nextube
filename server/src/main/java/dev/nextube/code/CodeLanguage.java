package dev.nextube.code;

import java.util.Locale;
import java.util.Optional;

/** The languages the extractor knows. The labels are what the screen shows. */
public enum CodeLanguage {
    JAVA("Java", "java", "Main"),
    PYTHON("Python", "py", "main"),
    JAVASCRIPT("JavaScript", "js", "main"),
    CPP("C++", "cpp", "main");

    private final String label;
    private final String extension;
    private final String defaultName;

    CodeLanguage(String label, String extension, String defaultName) {
        this.label = label;
        this.extension = extension;
        this.defaultName = defaultName;
    }

    public String label() {
        return label;
    }

    public String extension() {
        return extension;
    }

    /** The file name (without extension) used when the code itself does not name one. */
    public String defaultName() {
        return defaultName;
    }

    /** {@code "java"}, {@code "Java"}, {@code "c++"}, {@code "cpp"}, {@code "js"} and so on; empty for "auto" or unknown. */
    public static Optional<CodeLanguage> parse(String name) {
        if (name == null) {
            return Optional.empty();
        }
        return switch (name.strip().toLowerCase(Locale.ROOT)) {
            case "java" -> Optional.of(JAVA);
            case "python", "py" -> Optional.of(PYTHON);
            case "javascript", "js" -> Optional.of(JAVASCRIPT);
            case "c++", "cpp" -> Optional.of(CPP);
            default -> Optional.empty();
        };
    }
}
