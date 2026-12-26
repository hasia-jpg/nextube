package dev.nextube.code;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Finds the blocks of code inside a piece of text (a description or a comment).
 *
 * <p>A block is a run of lines that {@link LineScorer} calls code. Comments may sit inside it, and
 * so may a couple of blank lines (more while a brace is still open). A line of ordinary writing ends it.
 * The block is cut from its first to its last code line, so the sentence before it and the "thanks for
 * watching" after it are left out.
 */
public final class CodeFinder {

    private static final int GAP_OUTSIDE_BRACES = 2;
    private static final int GAP_INSIDE_BRACES = 6;

    private CodeFinder() {
    }

    /**
     * @param text      the code, with its original indentation, lines joined by {@code \n}
     * @param codeLines how many of its lines were recognised as code (the others are blank lines or comments)
     */
    public record Block(String text, int startLine, int endLine, int codeLines) {
    }

    /** All blocks in the text, in order. {@code language} null accepts the signs of every language. */
    public static List<Block> blocks(String text, CodeLanguage language) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String[] lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        List<Block> found = new ArrayList<>();
        int start = -1;
        int last = -1;
        int codeLines = 0;
        int gap = 0;
        int depth = 0;
        for (int i = 0; i < lines.length; i++) {
            LineScorer.Kind kind = LineScorer.classify(lines[i], language);
            switch (kind) {
                case CODE -> {
                    if (start < 0) {
                        start = i;
                        depth = 0;
                    }
                    last = i;
                    gap = 0;
                    codeLines++;
                    depth = Math.max(0, depth + count(lines[i], '{') - count(lines[i], '}'));
                }
                case PROSE -> {
                    close(found, lines, start, last, codeLines);
                    start = -1;
                    last = -1;
                    codeLines = 0;
                    gap = 0;
                    depth = 0;
                }
                default -> {
                    if (start >= 0 && !LineScorer.isComment(lines[i])) {
                        gap++;
                        if (gap > (depth > 0 ? GAP_INSIDE_BRACES : GAP_OUTSIDE_BRACES)) {
                            close(found, lines, start, last, codeLines);
                            start = -1;
                            last = -1;
                            codeLines = 0;
                            gap = 0;
                            depth = 0;
                        }
                    }
                }
            }
        }
        close(found, lines, start, last, codeLines);
        return found;
    }

    /** The block with the most code lines (the first one if tied) that has at least {@code minCodeLines}. */
    public static Optional<Block> best(String text, CodeLanguage language, int minCodeLines) {
        return blocks(text, language).stream()
                .filter(b -> b.codeLines() >= minCodeLines)
                .max(Comparator.comparingInt(Block::codeLines).thenComparing(Comparator.comparingInt(Block::startLine).reversed()));
    }

    /** Names the language of a block by counting each language's own signs; empty when none shows any. */
    public static Optional<CodeLanguage> detect(String code) {
        CodeLanguage best = null;
        int bestHits = 0;
        for (CodeLanguage language : CodeLanguage.values()) {
            int hits = LineScorer.signatureHits(code, language);
            if (hits > bestHits) {
                best = language;
                bestHits = hits;
            }
        }
        return Optional.ofNullable(best);
    }

    private static void close(List<Block> found, String[] lines, int start, int last, int codeLines) {
        if (start < 0 || last < start) {
            return;
        }
        found.add(new Block(String.join("\n", java.util.Arrays.copyOfRange(lines, start, last + 1)), start, last,
                codeLines));
    }

    private static int count(String text, char c) {
        int n = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == c) {
                n++;
            }
        }
        return n;
    }
}
