package dev.nextube.transcripts;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Finds a phrase in the transcripts of several jobs. It reads the captions each transcript job keeps next to
 * its files, so it works whatever output formats were chosen and always knows the time of a match.
 *
 * <p>Captions are cut into short lines, so the lines of a video are joined before searching: a phrase that
 * runs over the end of a line is still found.
 */
public final class TranscriptSearch {

    public static final int MIN_QUERY = 2;
    public static final int MAX_QUERY = 100;
    /** Videos read for one search; the newest jobs come first. */
    static final int MAX_VIDEOS = 500;
    /** Matches shown per video; {@link VideoMatches#total} counts them all. */
    static final int MAX_MATCHES_PER_VIDEO = 5;
    /** Characters of context on each side of a match. */
    static final int CONTEXT = 70;

    private static final Pattern CAPTION_FILE = Pattern.compile("^([A-Za-z0-9_-]{11})\\.vtt$");

    private TranscriptSearch() {
    }

    /** A job and the folder that holds its {@code captions} folder. */
    public record Source(String jobId, Path jobDir) {
    }

    /** One place where the phrase is said. {@code match} is the text as spoken, between its context. */
    public record Match(long seconds, String before, String match, String after) {
    }

    public record VideoMatches(String jobId, String videoId, String title, String language, int total,
                               List<Match> matches) {
    }

    /**
     * @param searched  how many videos were read
     * @param truncated true when there were more than {@link #MAX_VIDEOS}
     */
    public record Result(int searched, boolean truncated, List<VideoMatches> videos) {
    }

    /** @param sources newest first; a video that is in several jobs is searched once, in the newest */
    public static Result search(List<Source> sources, String query) {
        Pattern phrase = phrase(query);
        Set<String> seen = new HashSet<>();
        List<VideoMatches> found = new ArrayList<>();
        for (Source source : sources) {
            Path captions = source.jobDir().resolve("captions");
            for (String videoId : videosIn(captions)) {
                if (seen.contains(videoId)) {
                    continue;
                }
                if (seen.size() >= MAX_VIDEOS) {
                    return new Result(seen.size(), true, found);
                }
                Optional<Transcript> transcript = TranscriptRunner.readCache(videoId, captions);
                if (transcript.isEmpty()) {
                    continue; // damaged or just deleted; an older job may still have it
                }
                seen.add(videoId);
                VideoMatches matches = searchOne(source.jobId(), transcript.get(), phrase);
                if (matches.total() > 0) {
                    found.add(matches);
                }
            }
        }
        return new Result(seen.size(), false, found);
    }

    /** The words of the query in order, ignoring case, with any space between them. */
    private static Pattern phrase(String query) {
        String regex = Arrays.stream(query.strip().split("\\s+")).map(Pattern::quote)
                .collect(Collectors.joining("\\s+"));
        return Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    private static VideoMatches searchOne(String jobId, Transcript transcript, Pattern phrase) {
        List<Cue> cues = transcript.cues();
        int[] starts = new int[cues.size()];
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < cues.size(); i++) {
            if (i > 0) {
                text.append(' ');
            }
            starts[i] = text.length();
            text.append(cues.get(i).text());
        }
        List<Match> matches = new ArrayList<>();
        int total = 0;
        Matcher m = phrase.matcher(text);
        while (m.find()) {
            total++;
            if (matches.size() < MAX_MATCHES_PER_VIDEO) {
                int at = Arrays.binarySearch(starts, m.start());
                Cue cue = cues.get(at >= 0 ? at : -at - 2);
                matches.add(new Match((long) Math.floor(cue.start()), before(text, m.start()), m.group(),
                        after(text, m.end())));
            }
        }
        return new VideoMatches(jobId, transcript.videoId(), transcript.title(), transcript.language(), total, matches);
    }

    private static String before(CharSequence text, int end) {
        int from = Math.max(0, end - CONTEXT);
        if (from == 0) {
            return text.subSequence(0, end).toString();
        }
        int space = from;
        while (space < end && text.charAt(space) != ' ') {
            space++; // start at a whole word when there is one
        }
        return "\u2026" + text.subSequence(space < end ? space + 1 : wholeCharacter(text, from), end);
    }

    private static String after(CharSequence text, int start) {
        int to = Math.min(text.length(), start + CONTEXT);
        if (to == text.length()) {
            return text.subSequence(start, to).toString();
        }
        int space = to;
        while (space > start && text.charAt(space) != ' ') {
            space--;
        }
        return text.subSequence(start, space > start ? space : wholeCharacter(text, to)) + "\u2026";
    }

    /** Never cut an emoji or other two-part character in half. */
    private static int wholeCharacter(CharSequence text, int at) {
        return Character.isLowSurrogate(text.charAt(at)) ? at + 1 : at;
    }

    private static List<String> videosIn(Path captions) {
        if (!Files.isDirectory(captions, LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(captions)) {
            return files.map(p -> CAPTION_FILE.matcher(p.getFileName().toString()))
                    .filter(Matcher::matches).map(m -> m.group(1)).sorted().toList();
        } catch (IOException e) {
            return List.of(); // the job was deleted meanwhile
        }
    }
}
