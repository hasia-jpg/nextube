package dev.nextube.code;

import dev.nextube.core.JobInterruptedException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Downloads a public GitHub repository's default branch as a ZIP.
 *
 * <p>The link came from a video description, so it is untrusted: only {@code https://github.com/owner/repo}
 * is accepted, the address requested is built from those two validated names (never taken from the text),
 * redirects are not followed, the size is capped while reading, and the result must start like a ZIP file.
 * No GitHub token is used, so private repositories are simply "not found".
 */
public final class GitHubZipFetcher implements RepoFetcher {

    private static final Pattern REPO_URL =
            Pattern.compile("https://github\\.com/([A-Za-z0-9][A-Za-z0-9-]{0,38})/([A-Za-z0-9._-]{1,100})");
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration TOTAL_TIMEOUT = Duration.ofMinutes(3);

    private final String baseUrl;
    private final HttpClient client;

    public GitHubZipFetcher() {
        this("https://codeload.github.com");
    }

    /** @param baseUrl where the ZIPs are fetched from; only tests use another one */
    GitHubZipFetcher(String baseUrl) {
        this.baseUrl = baseUrl;
        this.client = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .proxy(ProxySelector.getDefault())
                .build();
    }

    @Override
    public Result fetch(String repoUrl, Path target, long maxBytes, BooleanSupplier shouldStop) {
        Matcher m = REPO_URL.matcher(repoUrl == null ? "" : repoUrl);
        if (!m.matches() || m.group(2).equals(".") || m.group(2).equals("..")) {
            return Result.failed("not a repository link");
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/" + m.group(1) + "/" + m.group(2) + "/zip/HEAD"))
                .timeout(TOTAL_TIMEOUT)
                .header("User-Agent", "nextube")
                .GET()
                .build();
        Path part = target.resolveSibling(target.getFileName() + ".part");
        try {
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                int status = response.statusCode();
                if (status == 404) {
                    return Result.failed("not found (the repository is private, was removed, or is empty)");
                }
                if (status == 403 || status == 429) {
                    return Result.failed("GitHub is rate limiting requests; try again later");
                }
                if (status >= 300 && status < 400) {
                    return Result.failed("the repository has moved");
                }
                if (status != 200) {
                    return Result.failed("GitHub answered with status " + status);
                }
                if (response.headers().firstValueAsLong("content-length").orElse(0) > maxBytes) {
                    return Result.failed("larger than the " + megabytes(maxBytes) + " MB limit");
                }
                return save(body, part, target, maxBytes, shouldStop);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new JobInterruptedException();
        } catch (IOException e) {
            return Result.failed("could not be downloaded (" + e.getClass().getSimpleName() + ")");
        } finally {
            try {
                Files.deleteIfExists(part); // gone already after a successful move
            } catch (IOException e) {
                // a stray partial file is removed with the job's folder
            }
        }
    }

    private static Result save(InputStream body, Path part, Path target, long maxBytes, BooleanSupplier shouldStop)
            throws IOException {
        long deadline = System.nanoTime() + TOTAL_TIMEOUT.toNanos(); // the request timeout does not cover the body
        long total = 0;
        byte[] buffer = new byte[16 * 1024];
        byte[] start = new byte[2];
        Files.createDirectories(part.getParent());
        try (OutputStream out = Files.newOutputStream(part)) {
            for (int n = body.read(buffer); n >= 0; n = body.read(buffer)) {
                if (shouldStop.getAsBoolean()) {
                    throw new JobInterruptedException();
                }
                if (System.nanoTime() > deadline) {
                    return Result.failed("took too long to download");
                }
                for (int i = 0; i < n && total + i < 2; i++) {
                    start[(int) total + i] = buffer[i];
                }
                total += n;
                if (total > maxBytes) {
                    return Result.failed("larger than the " + megabytes(maxBytes) + " MB limit");
                }
                out.write(buffer, 0, n);
            }
        }
        if (total < 4 || start[0] != 'P' || start[1] != 'K') {
            return Result.failed("GitHub did not send a ZIP file");
        }
        Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
        return Result.saved(total);
    }

    private static long megabytes(long bytes) {
        return Math.max(1, bytes / (1024 * 1024));
    }
}
