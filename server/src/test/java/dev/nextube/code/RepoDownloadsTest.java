package dev.nextube.code;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import dev.nextube.core.JobInterruptedException;
import dev.nextube.download.DownloadContext;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RepoDownloadsTest {

    private static final class Ctx implements DownloadContext {
        final List<String> logs = new ArrayList<>();
        boolean stop;

        @Override
        public void log(String message) {
            logs.add(message);
        }

        @Override
        public void progress(double percent, String speed, String eta) {
        }

        @Override
        public boolean shouldStop() {
            return stop;
        }
    }

    private static final byte[] ZIP = "PK\u0003\u0004 pretend zip content".getBytes(StandardCharsets.ISO_8859_1);

    /** A stand-in for codeload.github.com: the repository name decides how it answers. */
    private static HttpServer server(List<String> requested) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            requested.add(path);
            int status = 200;
            byte[] body = ZIP;
            if (path.contains("/missing/")) {
                status = 404;
                body = new byte[0];
            } else if (path.contains("/limited/")) {
                status = 429;
                body = new byte[0];
            } else if (path.contains("/moved/")) {
                status = 301;
                body = new byte[0];
                exchange.getResponseHeaders().add("Location", "https://example.com/evil.zip");
            } else if (path.contains("/html/")) {
                body = "<html>not a zip</html>".getBytes(StandardCharsets.UTF_8);
            } else if (path.contains("/huge/") || path.contains("/hugechunked/")) {
                body = new byte[50_000];
                body[0] = 'P';
                body[1] = 'K';
            }
            boolean chunked = path.contains("/hugechunked/");
            exchange.sendResponseHeaders(status, body.length == 0 ? -1 : chunked ? 0 : body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            } catch (IOException ignored) {
                // the client gives up on an oversized answer
            }
        });
        server.start();
        return server;
    }

    private static GitHubZipFetcher fetcherFor(HttpServer server) {
        return new GitHubZipFetcher("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @Test
    void savesAZipFromTheAddressBuiltFromOwnerAndRepository() throws IOException {
        List<String> requested = new ArrayList<>();
        HttpServer server = server(requested);
        try {
            Path target = Files.createTempDirectory("repo").resolve("o__r.zip");
            RepoFetcher.Result result = fetcherFor(server)
                    .fetch("https://github.com/owner/My.Repo", target, 10_000, () -> false);
            assertTrue(result.ok(), String.valueOf(result.problem()));
            assertEquals(ZIP.length, result.size());
            assertEquals(ZIP.length, Files.size(target));
            assertEquals(List.of("/owner/My.Repo/zip/HEAD"), requested);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void everyWayOfFailingLeavesNoFileBehindAndSaysWhy() throws IOException {
        List<String> requested = new ArrayList<>();
        HttpServer server = server(requested);
        try {
            Path dir = Files.createTempDirectory("repo");
            String[][] cases = {
                {"missing", "not found"},
                {"limited", "rate limiting"},
                {"moved", "moved"},
                {"html", "not send a ZIP"},
                {"huge", "larger than"},
                {"hugechunked", "larger than"},
            };
            for (String[] c : cases) {
                Path target = dir.resolve(c[0] + ".zip");
                RepoFetcher.Result result = fetcherFor(server)
                        .fetch("https://github.com/" + c[0] + "/repo", target, 10_000, () -> false);
                assertFalse(result.ok(), c[0]);
                assertTrue(result.problem().contains(c[1]), c[0] + ": " + result.problem());
                assertFalse(Files.exists(target), c[0]);
                assertFalse(Files.exists(dir.resolve(c[0] + ".zip.part")), c[0] + " left a partial file");
            }
        } finally {
            server.stop(0);
        }
    }

    @Test
    void onlyARealRepositoryLinkIsEverRequested() throws IOException {
        List<String> requested = new ArrayList<>();
        HttpServer server = server(requested);
        try {
            Path target = Files.createTempDirectory("repo").resolve("x.zip");
            for (String bad : new String[] {
                    null, "", "https://example.com/a/b", "http://github.com/a/b", "https://github.com/a",
                    "https://github.com/a/..", "https://github.com/a/.", "https://github.com/a/b/c",
                    "https://github.com/a/b?x=1", "https://github.com.evil.com/a/b", "https://github.com/a b/c"}) {
                assertFalse(fetcherFor(server).fetch(bad, target, 10_000, () -> false).ok(), String.valueOf(bad));
            }
            assertTrue(requested.isEmpty(), requested.toString());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void cancellingDuringADownloadStopsTheJobAndRemovesThePartialFile() throws IOException {
        List<String> requested = new ArrayList<>();
        HttpServer server = server(requested);
        try {
            Path dir = Files.createTempDirectory("repo");
            Path target = dir.resolve("x.zip");
            assertThrows(JobInterruptedException.class, () -> fetcherFor(server)
                    .fetch("https://github.com/owner/repo", target, 10_000, () -> true));
            assertFalse(Files.exists(target));
            assertFalse(Files.exists(dir.resolve("x.zip.part")));
        } finally {
            server.stop(0);
        }
    }

    // ---- the job's side --------------------------------------------------------------------------------

    private static CodeIndex.Entry entry(String... repos) {
        return new CodeIndex.Entry("id", "title", CodeStatus.CODE_FOUND, null, null, null, List.of(repos), null);
    }

    /** Writes a file of {@code size} bytes, or fails for repositories whose name contains "bad". */
    private static RepoFetcher fake(List<String> asked, long size) {
        return (url, target, maxBytes, stop) -> {
            asked.add(url);
            if (url.contains("bad")) {
                return RepoFetcher.Result.failed("not found");
            }
            if (size > maxBytes) {
                return RepoFetcher.Result.failed("larger than the limit");
            }
            try {
                Files.createDirectories(target.getParent());
                Files.write(target, new byte[(int) size]);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            return RepoFetcher.Result.saved(size);
        };
    }

    @Test
    void eachRepositoryIsFetchedOnceAndAFailureIsListedWithoutStoppingTheOthers() throws IOException {
        Path files = Files.createTempDirectory("job");
        List<String> asked = new ArrayList<>();
        Ctx ctx = new Ctx();
        int saved = RepoDownloads.fetchAll(List.of(
                entry("https://github.com/A/one", "https://github.com/a/bad"),
                entry("https://github.com/a/ONE", "https://github.com/b/two")), files, fake(asked, 10), ctx);
        assertEquals(2, saved);
        assertEquals(3, asked.size(), "the same repository in another spelling is not fetched again: " + asked);
        assertTrue(Files.exists(files.resolve("repos/A__one.zip")));
        assertTrue(Files.exists(files.resolve("repos/b__two.zip")));
        String problems = Files.readString(files.resolve("repos/not_downloaded.txt"));
        assertTrue(problems.contains("https://github.com/a/bad") && problems.contains("not found"), problems);
    }

    @Test
    void aRetriedJobKeepsWhatItHasAndRemovesAStaleProblemList() throws IOException {
        Path files = Files.createTempDirectory("job");
        RepoDownloads.fetchAll(List.of(entry("https://github.com/a/one")), files, fake(new ArrayList<>(), 10), new Ctx());
        Files.writeString(files.resolve("repos/not_downloaded.txt"), "old");
        List<String> asked = new ArrayList<>();
        assertEquals(1, RepoDownloads.fetchAll(List.of(entry("https://github.com/a/one")), files,
                fake(asked, 10), new Ctx()));
        assertTrue(asked.isEmpty());
        assertFalse(Files.exists(files.resolve("repos/not_downloaded.txt")));
    }

    @Test
    void thereIsALimitOnHowManyRepositoriesAJobDownloads() throws IOException {
        Path files = Files.createTempDirectory("job");
        List<CodeIndex.Entry> entries = new ArrayList<>();
        for (int i = 0; i < RepoDownloads.MAX_REPOS + 3; i++) {
            entries.add(entry("https://github.com/owner/repo" + i));
        }
        List<String> asked = new ArrayList<>();
        assertEquals(RepoDownloads.MAX_REPOS, RepoDownloads.fetchAll(entries, files, fake(asked, 10), new Ctx()));
        assertEquals(RepoDownloads.MAX_REPOS, asked.size());
        assertEquals(3, Files.readAllLines(files.resolve("repos/not_downloaded.txt")).size());
    }

    @Test
    void nothingToDownloadCreatesNothingAndACancelStopsBeforeTheNextOne() throws IOException {
        Path files = Files.createTempDirectory("job");
        assertEquals(0, RepoDownloads.fetchAll(List.of(entry()), files, fake(new ArrayList<>(), 10), new Ctx()));
        assertFalse(Files.exists(files.resolve("repos")));
        Ctx ctx = new Ctx();
        ctx.stop = true;
        List<String> asked = new ArrayList<>();
        assertThrows(JobInterruptedException.class, () -> RepoDownloads.fetchAll(
                List.of(entry("https://github.com/a/one")), files, fake(asked, 10), ctx));
        assertTrue(asked.isEmpty());
    }

    @Test
    void theOptionIsOffUnlessAsked() {
        assertFalse(CodeOptions.defaults().downloadRepos());
        assertFalse(CodeOptions.of(null, null, null, null, null, null).downloadRepos());
        assertTrue(CodeOptions.of(null, null, null, null, null, null, true, null).downloadRepos());
    }
}
