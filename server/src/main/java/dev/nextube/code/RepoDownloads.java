package dev.nextube.code;

import dev.nextube.core.JobInterruptedException;
import dev.nextube.download.DownloadContext;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Downloads the repositories a code job found, once each, into {@code files/repos/}. A repository that cannot
 * be saved is listed in {@code repos/not_downloaded.txt} and never fails the job.
 */
final class RepoDownloads {

    static final int MAX_REPOS = 10;
    static final long MAX_REPO_BYTES = 50L * 1024 * 1024;
    static final long MAX_TOTAL_BYTES = 200L * 1024 * 1024;

    private RepoDownloads() {
    }

    /** @return how many repository ZIPs are present afterwards */
    static int fetchAll(List<CodeIndex.Entry> entries, Path filesDir, RepoFetcher fetcher, DownloadContext ctx) {
        // the same repository is often linked under every video of a course: ignore case, keep the first spelling
        Map<String, String> repos = new LinkedHashMap<>();
        for (CodeIndex.Entry entry : entries) {
            for (String url : entry.repos()) {
                repos.putIfAbsent(url.toLowerCase(Locale.ROOT), url);
            }
        }
        Path folder = filesDir.resolve("repos");
        List<String> problems = new ArrayList<>();
        int saved = 0;
        int attempted = 0;
        long total = 0;
        for (String url : repos.values()) {
            if (ctx.shouldStop()) {
                throw new JobInterruptedException();
            }
            Path target = folder.resolve(fileName(url));
            long existing = sizeOf(target);
            if (existing > 0) { // a retried job keeps what it already has
                saved++;
                total += existing;
                continue;
            }
            if (attempted >= MAX_REPOS) {
                problems.add(url + "  (only " + MAX_REPOS + " repositories are downloaded per job)");
                continue;
            }
            long room = Math.min(MAX_REPO_BYTES, MAX_TOTAL_BYTES - total);
            if (room <= 0) {
                problems.add(url + "  (the job's repository size limit is used up)");
                continue;
            }
            attempted++;
            RepoFetcher.Result result = fetcher.fetch(url, target, room, ctx::shouldStop);
            if (result.ok()) {
                saved++;
                total += result.size();
                ctx.log("[code] saved repository " + url);
            } else {
                problems.add(url + "  (" + result.problem() + ")");
                ctx.log("[code] repository " + url + " not downloaded: " + result.problem());
            }
        }
        Path notDownloaded = folder.resolve("not_downloaded.txt");
        try {
            if (problems.isEmpty()) {
                Files.deleteIfExists(notDownloaded);
            } else {
                Files.createDirectories(folder);
                Files.writeString(notDownloaded, String.join("\n", problems) + "\n", StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write the list of repositories", e);
        }
        return saved;
    }

    /** {@code owner__repo.zip}; the link was already validated by {@link GitHubLinks}, this only flattens it. */
    static String fileName(String url) {
        String path = url.substring(url.indexOf("github.com/") + "github.com/".length());
        return path.replace("/", "__").replaceAll("[^A-Za-z0-9._-]", "_") + ".zip";
    }

    private static long sizeOf(Path file) {
        try {
            return Files.isRegularFile(file) ? Files.size(file) : 0;
        } catch (IOException e) {
            return 0;
        }
    }
}
