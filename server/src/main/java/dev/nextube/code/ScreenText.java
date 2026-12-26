package dev.nextube.code;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Turns what Tesseract read in one picture back into lines of text that look like the screen did.
 *
 * <p>Tesseract's plain text drops the space at the start of a line, and without it Python code is worthless.
 * Its table output (TSV) says where every word stood, so the indentation and blank lines are rebuilt from the
 * positions. An editor's line numbers show where the code starts: they, and the sidebar left of them, go.
 */
final class ScreenText {

    private ScreenText() {
    }

    private record Word(int left, int right, int top, String text) {
    }

    private static final Pattern NUMBER = Pattern.compile("\\d{1,4}");
    /** The {@code In [12]:} in front of a notebook cell. */
    private static final Pattern PROMPT = Pattern.compile("^\\W*(In|Out) ?[\\[{(][\\d\\s*]*[\\])}]:");
    private static final Pattern ZERO = Pattern.compile("@(?![A-Za-z])");
    private static final Pattern DUNDER = Pattern.compile("(?<!\\w)_{1,3} ?(name|main|init|str|repr) ?_{1,3}(?!\\w)");

    /**
     * @param text      the lines, code and everything else on the screen
     * @param codeStart where the code starts when something stands left of the line numbers (a sidebar), which
     *                  spoils the rows it shares with the code; 0 when nothing does
     */
    record Page(String text, int codeStart) {
    }

    /** @param tsv Tesseract's output lines; anything that is not a word row is skipped */
    static Page fromTsv(List<String> tsv) {
        List<List<Word>> rows = rows(tsv);
        double charWidth = median(rows.stream().flatMap(List::stream).filter(w -> w.text().length() >= 3)
                .map(w -> (double) (w.right() - w.left()) / w.text().length()).toList());
        if (charWidth <= 0) {
            return new Page("", 0);
        }
        int codeStart = afterLineNumbers(rows, charWidth);
        List<Double> steps = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) {
            steps.add((double) rows.get(i).get(0).top() - rows.get(i - 1).get(0).top());
        }
        double pitch = Math.max(1, median(steps));

        StringBuilder out = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            for (long blank = i == 0 ? 0 : Math.min(2, Math.round(steps.get(i - 1) / pitch) - 1); blank > 0; blank--) {
                out.append('\n');
            }
            List<Word> words = rows.get(i).stream().filter(w -> w.left() >= codeStart).toList();
            out.append(line(words, codeStart, charWidth)).append('\n');
        }
        boolean sidebar = rows.stream().filter(r -> r.get(0).right() < codeStart - 8 * charWidth).count() >= 3;
        return new Page(out.toString(), sidebar ? codeStart : 0);
    }

    private static List<List<Word>> rows(List<String> tsv) {
        Map<String, List<Word>> rows = new LinkedHashMap<>();
        for (String line : tsv) {
            // level, page, block, paragraph, line, word, left, top, width, height, confidence, text
            String[] c = line.split("\t", -1);
            if (c.length != 12 || !c[0].equals("5") || c[11].isBlank()) {
                continue;
            }
            int left = Integer.parseInt(c[6]);
            rows.computeIfAbsent(c[2] + "." + c[3] + "." + c[4], k -> new ArrayList<>())
                    .add(new Word(left, left + Integer.parseInt(c[8]), Integer.parseInt(c[7]), c[11].strip()));
        }
        return new ArrayList<>(rows.values());
    }

    /**
     * Where the code starts: just right of the line numbers, or 0 when there are none. Line numbers are numbers
     * that end at the same place on several rows and grow downwards.
     */
    private static int afterLineNumbers(List<List<Word>> rows, double charWidth) {
        List<Word> numbers = rows.stream().flatMap(List::stream)
                .filter(w -> NUMBER.matcher(w.text()).matches()).toList();
        int best = 0;
        int bestCount = 3; // fewer than four could be anything
        for (Word candidate : numbers) {
            List<Integer> column = numbers.stream()
                    .filter(w -> Math.abs(w.right() - candidate.right()) < charWidth * 0.6)
                    .map(w -> Integer.parseInt(w.text())).toList();
            long growing = 0;
            for (int i = 1; i < column.size(); i++) {
                growing += column.get(i) > column.get(i - 1) ? 1 : 0;
            }
            if (column.size() > bestCount && growing >= (column.size() - 1) * 0.8) {
                bestCount = column.size();
                best = (int) (candidate.right() + charWidth * 0.6);
            }
        }
        return best;
    }

    private static String line(List<Word> words, int start, double charWidth) {
        StringBuilder text = new StringBuilder();
        int end = start;
        for (Word word : words) {
            double gap = (word.left() - end) / charWidth;
            // in the fixed-width letters of an editor a real space is at least about one letter wide
            text.repeat(' ', text.isEmpty() ? (int) Math.max(0, Math.round(gap)) : gap >= 0.9 ? 1 : 0).append(word.text());
            end = word.right();
            var prompt = PROMPT.matcher(text.toString().strip());
            if (prompt.matches()) {
                text.setLength(0);
                end = start;
            }
        }
        String fixed = text.toString().replace('\u201c', '"').replace('\u201d', '"').replace('\u2018', '\'')
                .replace('\u2019', '\'');
        fixed = ZERO.matcher(fixed).replaceAll("0"); // a zero with a slash or dot in it is read as @
        return DUNDER.matcher(fixed).replaceAll("__$1__");
    }

    /**
     * Takes the space all lines share off a block, and corrects indents that are one space out when every
     * line then fits steps of four (or two).
     */
    static String tidyIndent(String block) {
        String[] lines = block.split("\n", -1);
        int[] indent = new int[lines.length];
        int shared = Integer.MAX_VALUE;
        for (int i = 0; i < lines.length; i++) {
            indent[i] = lines[i].length() - lines[i].stripLeading().length();
            shared = lines[i].isBlank() ? shared : Math.min(shared, indent[i]);
        }
        int step = 1;
        for (int candidate : new int[] {2, 4}) {
            boolean fits = true;
            for (int i = 0; i < lines.length; i++) {
                int rest = (indent[i] - shared) % candidate;
                fits &= lines[i].isBlank() || rest <= 1 || rest == candidate - 1;
            }
            step = fits ? candidate : step;
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            int spaces = lines[i].isBlank() ? 0 : Math.round((float) (indent[i] - shared) / step) * step;
            out.append(" ".repeat(spaces)).append(lines[i].strip()).append(i < lines.length - 1 ? "\n" : "");
        }
        return out.toString();
    }

    private static double median(List<Double> values) {
        return values.isEmpty() ? 0 : values.stream().sorted().skip(values.size() / 2).findFirst().orElse(0.0);
    }
}
