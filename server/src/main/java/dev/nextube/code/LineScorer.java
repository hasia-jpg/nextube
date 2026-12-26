package dev.nextube.code;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Decides, line by line, whether text looks like code or like ordinary writing. A video description mixes
 * both: a sentence, a link, a list of timestamps, then a block of code, then "subscribe!".
 *
 * <p>Each line gets a code score and a prose score from simple signals (a trailing semicolon or brace, a
 * language keyword at the start, a link, a timestamp, a long sentence). It is a heuristic, not a parser:
 * it is tuned to keep the region of consecutive code lines and to ignore everything around it.
 */
final class LineScorer {

    enum Kind { BLANK, CODE, PROSE, NEUTRAL }

    private LineScorer() {
    }

    private static final Pattern COMMENT = Pattern.compile("^\\s*(//|/\\*|\\*/|\\*\\s|\\*$)");
    private static final Pattern PY_COMMENT = Pattern.compile("^\\s*#\\s");
    private static final Pattern ENDS_SEMICOLON = Pattern.compile(";\\s*$");
    private static final Pattern BRACE_END = Pattern.compile("[{}]\\s*$");
    private static final Pattern LONE_CLOSER = Pattern.compile("^\\s*[}\\])]+[;,]?\\s*$");
    private static final Pattern ASSIGN = Pattern.compile("\\w\\s*=\\s*[^=\\s]");
    private static final Pattern OPERATOR = Pattern.compile("==|!=|<=|>=|&&|\\|\\||=>|->|::");
    private static final Pattern CALL = Pattern.compile("\\w\\s*\\(.*\\)");
    private static final Pattern INDENTED = Pattern.compile("^(\\t|\\s{4,})\\S");
    private static final Pattern CODE_PUNCT = Pattern.compile("[;{}]|\\s=\\s|\\(\\)");

    private static final Pattern URL = Pattern.compile("(?i)\\bhttps?://|\\bwww\\.");
    private static final Pattern TIMESTAMP = Pattern.compile("^\\s*[\\[(]?\\d{1,2}:\\d{2}");
    private static final Pattern SOCIAL = Pattern.compile(
            "(?i)^\\s*#\\w+|\\b(subscribe|follow me|patreon|instagram|twitter|discord|facebook|tiktok|my channel|"
                    + "like and|chapters?:|links?:|source code:|support the channel|business inquiries|"
                    + "download (the )?(code|project)|check out|thanks for watching)\\b");
    private static final Pattern SENTENCE_END = Pattern.compile("[.!?:]\\s*$");

    /** Strong language signs: a match is worth two code points. */
    private static final Map<CodeLanguage, Pattern> STARTERS = Map.of(
            CodeLanguage.JAVA, Pattern.compile(
                    "^\\s*(import\\s+[\\w.*]+;|package\\s+[\\w.]+;|(public|private|protected)\\s+\\S|static\\s+\\S|final\\s+\\S"
                            + "|@\\w+|(class|interface|enum|record)\\s+\\w+|(void|int|long|double|float|boolean|char|byte|short|String|var)\\s+\\w+\\s*(=|\\(|;)"
                            + "|(List|Map|Set|Optional|ArrayList|HashMap)\\s*<.*>\\s+\\w+|(if|for|while|switch|catch)\\s*\\(|else\\s*(if\\b.*)?\\{?\\s*$"
                            + "|return\\b.*;|try\\s*\\{|throw\\s+new\\b|System\\.\\w+|new\\s+\\w+\\s*\\()"),
            CodeLanguage.PYTHON, Pattern.compile(
                    "^\\s*(def\\s+\\w+\\s*\\(.*\\)\\s*(->.*)?:|class\\s+\\w+.*:|import\\s+\\w+|from\\s+[\\w.]+\\s+import\\s"
                            + "|(if|elif|for|while|with|try|except|else|finally)\\b.*:\\s*$|return\\b|print\\s*\\(|@\\w+"
                            + "|\\w+\\s*=\\s*\\S|\\w+(\\.\\w+)*\\(.*\\)\\s*$|pass\\s*$|self\\.\\w+)"),
            CodeLanguage.JAVASCRIPT, Pattern.compile(
                    "^\\s*((const|let|var)\\s+\\w+|(async\\s+)?function\\b|export\\s+|import\\s+.*\\bfrom\\b|console\\.\\w+\\("
                            + "|.*=>|(if|for|while|switch)\\s*\\(|return\\b.*|\\w+\\.\\w+\\(.*\\);?\\s*$|require\\()"),
            CodeLanguage.CPP, Pattern.compile(
                    "^\\s*(#include\\b|#define\\b|using\\s+namespace\\b|int\\s+main\\b|std::|(int|void|double|float|char|bool|auto|string|size_t)\\s+\\w+\\s*(=|\\(|;|\\[)"
                            + "|template\\s*<|(class|struct)\\s+\\w+|cout\\b|cin\\b|return\\b.*;|(if|for|while|switch)\\s*\\()"));

    /** Signs that tell the languages apart; used to guess the language of a block. */
    private static final Map<CodeLanguage, List<Pattern>> SIGNATURES = Map.of(
            CodeLanguage.JAVA, List.of(Pattern.compile("\\b(public|private|protected)\\b"),
                    Pattern.compile("\\bSystem\\.(out|err)\\b"), Pattern.compile("\\b(String|Integer|List|Map)\\b"),
                    Pattern.compile("\\bimport\\s+java\\."), Pattern.compile("\\bvoid\\b"),
                    Pattern.compile("\\bnew\\s+[A-Z]\\w*\\s*[(<]"), Pattern.compile("@Override")),
            CodeLanguage.PYTHON, List.of(Pattern.compile("^\\s*def\\s+\\w+"), Pattern.compile("\\bprint\\s*\\("),
                    Pattern.compile(":\\s*$"), Pattern.compile("^\\s*(elif|except)\\b"), Pattern.compile("\\bself\\b"),
                    Pattern.compile("^\\s*from\\s+\\S+\\s+import\\b"), Pattern.compile("\\b(True|False|None)\\b")),
            CodeLanguage.JAVASCRIPT, List.of(Pattern.compile("\\b(const|let|var)\\s+\\w+"),
                    Pattern.compile("\\bfunction\\b"), Pattern.compile("=>"), Pattern.compile("\\bconsole\\.\\w+"),
                    Pattern.compile("\\brequire\\("), Pattern.compile("===|!==")),
            CodeLanguage.CPP, List.of(Pattern.compile("#include\\b"), Pattern.compile("\\bstd::"),
                    Pattern.compile("\\b(cout|cin)\\b"), Pattern.compile("\\bint\\s+main\\b"),
                    Pattern.compile("using\\s+namespace\\b"), Pattern.compile("<<|>>")));

    /** @param language null to accept the signs of every language */
    static Kind classify(String line, CodeLanguage language) {
        if (line.isBlank()) {
            return Kind.BLANK;
        }
        int code = codeScore(line, language);
        int prose = proseScore(line);
        if (code >= 2 && code > prose) {
            return Kind.CODE;
        }
        if (isComment(line)) {
            return Kind.NEUTRAL; // a comment can sit inside a block of code, but never starts or ends one
        }
        if (prose >= 2 && prose >= code) {
            return Kind.PROSE;
        }
        return Kind.NEUTRAL;
    }

    static boolean isComment(String line) {
        return COMMENT.matcher(line).find() || PY_COMMENT.matcher(line).find();
    }

    static int codeScore(String line, CodeLanguage language) {
        int score = 0;
        if (ENDS_SEMICOLON.matcher(line).find()) {
            score += 2;
        }
        if (BRACE_END.matcher(line).find()) {
            score += 2;
        }
        if (LONE_CLOSER.matcher(line).find()) {
            score += 2;
        }
        if (startsLikeCode(line, language)) {
            score += 2;
        }
        if (ASSIGN.matcher(line).find() || OPERATOR.matcher(line).find()) {
            score += 1;
        }
        if (CALL.matcher(line).find() && CODE_PUNCT.matcher(line).find()) {
            score += 1;
        }
        if (INDENTED.matcher(line).find() && CODE_PUNCT.matcher(line).find()) {
            score += 1;
        }
        return score;
    }

    static int proseScore(String line) {
        int score = 0;
        if (URL.matcher(line).find()) {
            score += 3;
        }
        if (TIMESTAMP.matcher(line).find()) {
            score += 3;
        }
        if (SOCIAL.matcher(line).find()) {
            score += 3;
        }
        String text = line.strip();
        int words = text.split("\\s+").length;
        if (words >= 5 && SENTENCE_END.matcher(text).find() && !CODE_PUNCT.matcher(text).find()
                && !ENDS_SEMICOLON.matcher(text).find()) {
            score += 2;
        }
        return score;
    }

    private static boolean startsLikeCode(String line, CodeLanguage language) {
        if (language != null) {
            return STARTERS.get(language).matcher(line).find();
        }
        for (Pattern p : STARTERS.values()) {
            if (p.matcher(line).find()) {
                return true;
            }
        }
        return false;
    }

    /** How many lines of {@code text} carry each language's signs; used to name the language of a block. */
    static int signatureHits(String text, CodeLanguage language) {
        int hits = 0;
        for (String line : text.split("\\R")) {
            for (Pattern p : SIGNATURES.get(language)) {
                if (p.matcher(line).find()) {
                    hits++;
                }
            }
        }
        return hits;
    }
}
