package dev.nextube.transcripts;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the subtitle files yt-dlp writes (WebVTT, and SRT as well) into clean cues.
 *
 * <p>YouTube's automatic captions are "rolling": every cue shows two lines, the first being the second
 * line of the cue before, and words carry inline timing tags. Read naively, every sentence appears two or
 * three times. When a file has those inline tags, a line that was already on screen in the previous cue is
 * dropped, so each line is kept once, at the time it first appeared. Files without the tags (captions a
 * person wrote) are left alone, so a speaker who really says the same thing twice keeps both.
 */
public final class SubtitleParser {

    private static final Pattern TIME = Pattern.compile("(?:(\\d{1,3}):)?(\\d{1,2}):(\\d{2})(?:[.,](\\d{1,3}))?");
    private static final Pattern ARROW = Pattern.compile("^\\s*(\\S+)\\s+-->\\s+(\\S+)");
    private static final Pattern INLINE_TIMING = Pattern.compile("<\\d{1,2}:\\d{2}(?::\\d{2})?[.,]\\d{1,3}>|<c[ .>]");
    private static final Pattern TAG = Pattern.compile("<[^>]*>");
    private static final Pattern ENTITY = Pattern.compile("&(#[xX][0-9a-fA-F]{1,6}|#[0-9]{1,7}|amp|lt|gt|quot|apos|nbsp);");
    private static final Pattern SPACES = Pattern.compile("[\\s\\u00a0]+");

    private SubtitleParser() {
    }

    private record Raw(double start, double end, List<String> lines) {
    }

    /** @return the cues in time order; empty when the text holds none */
    public static List<Cue> parse(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String normal = (text.startsWith("\uFEFF") ? text.substring(1) : text).replace("\r\n", "\n").replace('\r', '\n');
        boolean rolling = INLINE_TIMING.matcher(normal).find();

        List<Raw> raws = new ArrayList<>();
        for (String block : normal.split("\n{2,}")) {
            Raw raw = readBlock(block);
            if (raw != null) {
                raws.add(raw);
            }
        }
        raws.sort(Comparator.comparingDouble(Raw::start)); // stable: equal starts keep file order

        List<Cue> cues = new ArrayList<>();
        List<String> previousLines = List.of();
        String lastEmitted = null;
        for (Raw raw : raws) {
            List<String> kept = new ArrayList<>();
            for (String line : raw.lines()) {
                boolean repeat = rolling && (previousLines.contains(line) || line.equals(lastEmitted));
                if (!repeat) {
                    kept.add(line);
                }
            }
            previousLines = raw.lines();
            if (kept.isEmpty()) {
                continue;
            }
            String joined = String.join(" ", kept);
            lastEmitted = kept.get(kept.size() - 1);
            cues.add(new Cue(raw.start(), raw.end(), joined));
        }
        return fixEnds(cues);
    }

    private static Raw readBlock(String block) {
        String[] lines = block.split("\n");
        int arrow = -1;
        Matcher times = null;
        for (int i = 0; i < lines.length; i++) {
            Matcher m = ARROW.matcher(lines[i]);
            if (m.find()) {
                arrow = i;
                times = m;
                break;
            }
        }
        if (arrow < 0) {
            return null; // header, NOTE, STYLE or REGION block
        }
        Double start = seconds(times.group(1));
        Double end = seconds(times.group(2));
        if (start == null || end == null) {
            return null;
        }
        List<String> text = new ArrayList<>();
        for (int i = arrow + 1; i < lines.length; i++) {
            String clean = clean(lines[i]);
            if (!clean.isEmpty()) {
                text.add(clean);
            }
        }
        return text.isEmpty() ? null : new Raw(start, end, List.copyOf(text));
    }

    /** Seconds for {@code 00:01:02.500}, {@code 01:02,500} and the like; null when it is not a time. */
    static Double seconds(String value) {
        Matcher m = TIME.matcher(value);
        if (!m.matches()) {
            return null;
        }
        long hours = m.group(1) == null ? 0 : Long.parseLong(m.group(1));
        long minutes = Long.parseLong(m.group(2));
        long secs = Long.parseLong(m.group(3));
        String frac = m.group(4) == null ? "0" : m.group(4);
        long millis = Long.parseLong((frac + "00").substring(0, 3));
        return hours * 3600.0 + minutes * 60.0 + secs + millis / 1000.0;
    }

    private static String clean(String line) {
        String noTags = TAG.matcher(line).replaceAll("");
        return SPACES.matcher(decode(noTags)).replaceAll(" ").strip();
    }

    private static String decode(String text) {
        Matcher m = ENTITY.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String entity = m.group(1);
            String replacement = switch (entity) {
                case "amp" -> "&";
                case "lt" -> "<";
                case "gt" -> ">";
                case "quot" -> "\"";
                case "apos" -> "'";
                case "nbsp" -> " ";
                default -> codePoint(entity);
            };
            m.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static String codePoint(String entity) {
        try {
            int cp = entity.charAt(1) == 'x' || entity.charAt(1) == 'X'
                    ? Integer.parseInt(entity.substring(2), 16) : Integer.parseInt(entity.substring(1));
            return Character.isValidCodePoint(cp) ? new String(Character.toChars(cp)) : "";
        } catch (NumberFormatException e) {
            return "";
        }
    }

    /** No cue ends after the next one starts, and none is empty or backwards. */
    private static List<Cue> fixEnds(List<Cue> cues) {
        List<Cue> fixed = new ArrayList<>(cues.size());
        for (int i = 0; i < cues.size(); i++) {
            Cue cue = cues.get(i);
            Cue next = i + 1 < cues.size() ? cues.get(i + 1) : null;
            double end = cue.end();
            if (next != null && end > next.start() && next.start() > cue.start()) {
                end = next.start();
            }
            if (end <= cue.start()) {
                end = next != null && next.start() > cue.start() ? next.start() : cue.start() + 1.0;
            }
            fixed.add(new Cue(cue.start(), end, cue.text()));
        }
        return fixed;
    }
}
