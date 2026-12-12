package dev.nextube.code;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds links to GitHub repositories in a description or a comment. */
public final class GitHubLinks {

    private static final Pattern LINK = Pattern.compile(
            "(?<![\\w.-])(?:https?://)?(?:www\\.)?github\\.com/([A-Za-z0-9][A-Za-z0-9-]{0,38})/([A-Za-z0-9._-]{1,100})");

    /** First path parts that are GitHub's own pages, never a person's or a company's name. */
    private static final Set<String> RESERVED = Set.of("sponsors", "orgs", "settings", "topics", "marketplace",
            "features", "about", "login", "join", "pricing", "explore", "collections", "notifications", "issues",
            "pulls", "search", "enterprise", "apps", "site", "security", "codespaces", "organizations", "users",
            "trending", "readme", "contact", "customer-stories", "new", "account");

    private GitHubLinks() {
    }

    /**
     * Repository links in the text, as {@code https://github.com/owner/repo}, each once, in the order found.
     * A link to a person's page, a GitHub feature page, a file or an issue inside a repository still gives
     * the repository itself; a link with no repository part gives nothing.
     */
    public static List<String> find(String... texts) {
        Map<String, String> found = new LinkedHashMap<>();
        for (String text : texts) {
            if (text == null) {
                continue;
            }
            Matcher m = LINK.matcher(text);
            while (m.find()) {
                String owner = m.group(1);
                String repo = clean(m.group(2));
                if (repo.isEmpty() || RESERVED.contains(owner.toLowerCase(Locale.ROOT))) {
                    continue;
                }
                found.putIfAbsent((owner + "/" + repo).toLowerCase(Locale.ROOT), "https://github.com/" + owner + "/" + repo);
            }
        }
        return new ArrayList<>(found.values());
    }

    /** Drops punctuation that belongs to the sentence and a trailing {@code .git}. */
    private static String clean(String repo) {
        String r = repo;
        while (r.endsWith(".") || r.endsWith("-")) {
            r = r.substring(0, r.length() - 1);
        }
        if (r.toLowerCase(Locale.ROOT).endsWith(".git")) {
            r = r.substring(0, r.length() - 4);
        }
        return r.equals("") || r.equals(".") || r.equals("..") ? "" : r;
    }
}
