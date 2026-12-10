package dev.nextube.transcripts;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Decides which caption track to fetch, from the language priority list and what the video offers.
 *
 * <p>Order, which follows the Python transcript tool: a caption a person wrote, in the first priority
 * language that has one, beats an automatic caption in any priority language. If nothing in the list is
 * available and "any language" is on, the video's own language is used (written captions first, then the
 * automatic ones in the original language).
 *
 * <p>yt-dlp lists an automatic caption in every language YouTube can translate it into. Those are machine
 * translations, not what was said, so only the original-language track is a candidate: the one whose key
 * ends in {@code -orig}, or failing that the one matching the video's language.
 */
public final class LanguageChooser {

    private LanguageChooser() {
    }

    /**
     * @param key  the key to give yt-dlp's {@code --sub-langs}, for example {@code en} or {@code en-orig}
     * @param auto true for an automatic caption
     */
    public record Choice(String key, boolean auto) {
    }

    /**
     * @param priority      language codes, best first (for example {@code en}, {@code en-US})
     * @param anyLanguage   whether to fall back to whatever exists
     * @param manualKeys    the keys of yt-dlp's {@code subtitles} (written by a person)
     * @param autoKeys      the keys of yt-dlp's {@code automatic_captions}
     * @param videoLanguage the video's {@code language} field, or null when unknown
     */
    public static Optional<Choice> choose(List<String> priority, boolean anyLanguage, Collection<String> manualKeys,
                                          Collection<String> autoKeys, String videoLanguage) {
        List<String> manual = usable(manualKeys);
        List<String> auto = originalAutoKeys(usable(autoKeys), videoLanguage);

        for (String wanted : priority) {
            Optional<String> hit = best(wanted, manual, false);
            if (hit.isPresent()) {
                return Optional.of(new Choice(hit.get(), false));
            }
        }
        for (String wanted : priority) {
            Optional<String> hit = best(wanted, auto, true);
            if (hit.isPresent()) {
                return Optional.of(new Choice(hit.get(), true));
            }
        }
        if (!anyLanguage) {
            return Optional.empty();
        }
        if (!manual.isEmpty()) {
            Optional<String> own = videoLanguage == null ? Optional.empty() : best(videoLanguage, manual, false);
            return Optional.of(new Choice(own.orElse(manual.get(0)), false));
        }
        if (!auto.isEmpty()) {
            return Optional.of(new Choice(auto.get(0), true));
        }
        return Optional.empty();
    }

    /** Keys that are real caption tracks, sorted so the outcome never depends on map order. */
    private static List<String> usable(Collection<String> keys) {
        List<String> out = new ArrayList<>();
        if (keys != null) {
            for (String key : keys) {
                if (key != null && !key.isBlank() && !key.equals("live_chat")) {
                    out.add(key);
                }
            }
        }
        out.sort(String::compareTo);
        return out;
    }

    private static List<String> originalAutoKeys(List<String> keys, String videoLanguage) {
        List<String> orig = new ArrayList<>();
        for (String key : keys) {
            if (key.toLowerCase(Locale.ROOT).endsWith("-orig")) {
                orig.add(key);
            }
        }
        if (!orig.isEmpty()) {
            return orig;
        }
        List<String> own = new ArrayList<>();
        if (videoLanguage != null && !videoLanguage.isBlank()) {
            for (String key : keys) {
                if (matches(videoLanguage, key)) {
                    own.add(key);
                }
            }
        }
        return own;
    }

    /** Exact match first, then the first key that matches the language. */
    private static Optional<String> best(String wanted, List<String> keys, boolean auto) {
        Optional<String> first = Optional.empty();
        for (String key : keys) {
            String comparable = auto ? stripOrig(key) : key;
            if (normalise(comparable).equals(normalise(wanted))) {
                return Optional.of(key);
            }
            if (first.isEmpty() && matches(wanted, comparable)) {
                first = Optional.of(key);
            }
        }
        return first;
    }

    /** {@code en} matches {@code en-US} and {@code en-GB}, and {@code en-US} matches {@code en}. */
    static boolean matches(String wanted, String key) {
        String w = normalise(wanted);
        String k = normalise(stripOrig(key));
        return k.equals(w) || k.startsWith(w + "-") || w.startsWith(k + "-");
    }

    private static String stripOrig(String key) {
        return key.toLowerCase(Locale.ROOT).endsWith("-orig") ? key.substring(0, key.length() - 5) : key;
    }

    private static String normalise(String code) {
        return code.strip().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
