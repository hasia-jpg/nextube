package dev.nextube.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Checks and cleans an uploaded {@code cookies.txt} (Netscape format, the one yt-dlp reads).
 *
 * <p>A browser export holds cookies for every site the person uses. Only YouTube and Google cookies are
 * useful here, so everything else is dropped before anything is stored: the less is kept, the less can
 * leak. Lines that are not valid cookies are dropped too. Nothing from the file is ever put in an error
 * message, because it is a credential.
 */
public final class CookieFile {

    /** Largest upload accepted, in bytes. A real export is far smaller. */
    public static final int MAX_BYTES = 512 * 1024;

    private static final int MAX_LINE = 8192;
    private static final int MAX_COOKIES = 2000;
    private static final String HTTP_ONLY = "#HttpOnly_";
    private static final Pattern BOOL = Pattern.compile("TRUE|FALSE");
    private static final Pattern EXPIRY = Pattern.compile("\\d{1,12}");

    private CookieFile() {
    }

    /**
     * @param text    the cleaned file, ready to hand to yt-dlp
     * @param kept    how many cookies it holds
     * @param ignored how many lines were dropped (other sites, or not valid cookies)
     */
    public record Result(String text, int kept, int ignored) {
    }

    /** @throws NextubeException {@link ReasonCode#INVALID_COOKIES} when no usable cookie is left */
    public static Result clean(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NextubeException(ReasonCode.INVALID_COOKIES, "The cookies file is empty.");
        }
        String text = raw.startsWith("\uFEFF") ? raw.substring(1) : raw;
        List<String> kept = new ArrayList<>();
        int ignored = 0;
        int otherSites = 0;
        for (String line : text.split("\\r?\\n", -1)) {
            if (line.isBlank() || (line.startsWith("#") && !line.startsWith(HTTP_ONLY))) {
                continue; // blank lines and comments are normal
            }
            Boolean relevant = classify(line);
            if (relevant == null) {
                ignored++;
            } else if (relevant) {
                if (kept.size() < MAX_COOKIES) {
                    kept.add(line);
                } else {
                    ignored++;
                }
            } else {
                ignored++;
                otherSites++;
            }
        }
        if (kept.isEmpty()) {
            String why = otherSites > 0
                    ? "This file has no YouTube or Google cookies. Export them while signed in to YouTube."
                    : "No cookies could be read. Use a cookies.txt in Netscape format.";
            throw new NextubeException(ReasonCode.INVALID_COOKIES, why);
        }
        String out = "# Netscape HTTP Cookie File\n" + String.join("\n", kept) + "\n";
        return new Result(out, kept.size(), ignored);
    }

    /** True for a valid YouTube/Google cookie line, false for a valid one of another site, null when malformed. */
    private static Boolean classify(String line) {
        if (line.length() > MAX_LINE) {
            return null;
        }
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if ((c < 0x20 && c != '\t') || c == 0x7f) {
                return null; // control characters never belong in a cookie file
            }
        }
        String[] f = line.split("\t", -1);
        if (f.length != 7) {
            return null;
        }
        String domain = f[0].startsWith(HTTP_ONLY) ? f[0].substring(HTTP_ONLY.length()) : f[0];
        if (domain.isEmpty() || !BOOL.matcher(f[1]).matches() || !BOOL.matcher(f[3]).matches()
                || !EXPIRY.matcher(f[4]).matches() || f[5].isEmpty() || !f[2].startsWith("/")) {
            return null;
        }
        return isWanted(domain);
    }

    private static boolean isWanted(String domain) {
        String d = domain.toLowerCase(Locale.ROOT);
        if (d.startsWith(".")) {
            d = d.substring(1);
        }
        return d.equals("youtube.com") || d.endsWith(".youtube.com")
                || d.equals("google.com") || d.endsWith(".google.com");
    }
}
