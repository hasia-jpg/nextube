package dev.nextube.code;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Makes a pasted Java snippet a file that compiles: a class around loose methods, or a class with a
 * {@code main} around loose statements. Code that already declares a type is left as it is.
 */
public final class JavaWrapper {

    private static final Pattern TYPE = Pattern.compile(
            "(?m)^[ \\t]*((?:(?:public|protected|private|abstract|final|static|sealed|non-sealed|strictfp)\\s+)*)"
                    + "(?:class|interface|enum|record|@interface)\\s+([A-Za-z_]\\w*)");
    private static final Pattern IMPORT = Pattern.compile("^\\s*import\\s+[\\w.*\\s]+;\\s*$");
    private static final Pattern METHOD = Pattern.compile(
            "^\\s*(?:(?:public|private|protected|static|final|abstract|synchronized)\\s+)*"
                    + "(?!else\\b|return\\b|new\\b|throw\\b|case\\b)[\\w<>\\[\\],.? ]+\\s+\\w+\\s*\\([^;]*\\)\\s*"
                    + "(?:throws\\s+[\\w., ]+)?\\s*\\{?\\s*$");

    private JavaWrapper() {
    }

    /**
     * @param code      the file's text
     * @param className the name the file must have (without {@code .java}); {@code Main} when it declares none
     * @param wrapped   true when this method added the class
     */
    public record Result(String code, String className, boolean wrapped) {
    }

    public static Result wrap(String code, boolean wrap) {
        Matcher type = TYPE.matcher(code);
        String first = null;
        String publicOne = null;
        while (type.find()) {
            if (first == null) {
                first = type.group(2);
            }
            if (publicOne == null && type.group(1).contains("public")) {
                publicOne = type.group(2);
            }
        }
        if (first != null) {
            return new Result(code, publicOne != null ? publicOne : first, false);
        }
        if (!wrap) {
            return new Result(code, "Main", false);
        }

        List<String> imports = new ArrayList<>();
        List<String> body = new ArrayList<>();
        for (String line : code.split("\\R", -1)) {
            if (IMPORT.matcher(line).matches()) {
                imports.add(line.strip());
            } else {
                body.add(line);
            }
        }
        List<String> trimmed = dedent(trimBlank(body));
        boolean members = !trimmed.isEmpty() && firstCodeLineIsAMethod(trimmed);

        StringBuilder out = new StringBuilder();
        if (!imports.isEmpty()) {
            out.append(String.join("\n", imports)).append("\n\n");
        }
        out.append("public class Main {\n");
        if (members) {
            indent(out, trimmed, "    ");
        } else {
            out.append("    public static void main(String[] args) {\n");
            indent(out, trimmed, "        ");
            out.append("    }\n");
        }
        out.append("}\n");
        return new Result(out.toString(), "Main", true);
    }

    private static boolean firstCodeLineIsAMethod(List<String> lines) {
        for (String line : lines) {
            String t = line.strip();
            if (t.isEmpty() || t.startsWith("//") || t.startsWith("/*") || t.startsWith("*") || t.startsWith("@")) {
                continue;
            }
            return METHOD.matcher(line).matches();
        }
        return false;
    }

    private static List<String> trimBlank(List<String> lines) {
        int from = 0;
        int to = lines.size();
        while (from < to && lines.get(from).isBlank()) {
            from++;
        }
        while (to > from && lines.get(to - 1).isBlank()) {
            to--;
        }
        return new ArrayList<>(lines.subList(from, to));
    }

    /** Removes the indentation every non-blank line shares. */
    private static List<String> dedent(List<String> lines) {
        int common = Integer.MAX_VALUE;
        for (String line : lines) {
            if (!line.isBlank()) {
                int n = 0;
                while (n < line.length() && (line.charAt(n) == ' ' || line.charAt(n) == '\t')) {
                    n++;
                }
                common = Math.min(common, n);
            }
        }
        if (common == Integer.MAX_VALUE || common == 0) {
            return lines;
        }
        List<String> out = new ArrayList<>();
        for (String line : lines) {
            out.add(line.isBlank() ? "" : line.substring(common));
        }
        return out;
    }

    private static void indent(StringBuilder out, List<String> lines, String prefix) {
        for (String line : lines) {
            out.append(line.isBlank() ? "" : prefix + line).append('\n');
        }
    }
}
