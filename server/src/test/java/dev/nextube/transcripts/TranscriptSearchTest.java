package dev.nextube.transcripts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import dev.nextube.api.ApiExceptionHandler;
import dev.nextube.api.ClientLimits;
import dev.nextube.core.DownloadOptions;
import dev.nextube.jobs.JobManager;
import dev.nextube.storage.JobStorage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class TranscriptSearchTest {

    private static final String A = "AAAAAAAAAAA";
    private static final String B = "BBBBBBBBBBB";

    @TempDir
    Path root;

    private static void captions(Path jobDir, String videoId, String title, String... lines) throws IOException {
        Path dir = Files.createDirectories(jobDir.resolve("captions"));
        StringBuilder vtt = new StringBuilder("WEBVTT\n\n");
        for (int i = 0; i < lines.length; i++) {
            vtt.append(String.format("00:%02d:05.000 --> 00:%02d:09.000%n%s%n%n", i, i, lines[i]));
        }
        Files.writeString(dir.resolve(videoId + ".vtt"), vtt.toString().replace("\r\n", "\n"));
        Files.writeString(dir.resolve(videoId + ".meta"), title + "\nen\nfalse\n");
    }

    private TranscriptSearch.Result search(String query, String... jobs) {
        return TranscriptSearch.search(
                List.of(jobs).stream().map(j -> new TranscriptSearch.Source(j, root.resolve(j))).toList(), query);
    }

    @Test
    void findsAPhraseIgnoringCaseWithItsTimeAndContext() throws IOException {
        captions(root.resolve("j1"), A, "Loops", "Welcome back.", "A While Loop repeats.", "Bye.");
        TranscriptSearch.Result r = search("while loop", "j1");
        assertEquals(1, r.searched());
        TranscriptSearch.VideoMatches v = r.videos().get(0);
        assertEquals("Loops", v.title());
        assertEquals("j1", v.jobId());
        assertEquals(new TranscriptSearch.Match(65, "Welcome back. A ", "While Loop", " repeats. Bye."),
                v.matches().get(0));
    }

    @Test
    void aPhraseSplitOverTwoCaptionLinesIsFoundAtTheFirst() throws IOException {
        captions(root.resolve("j1"), A, "T", "this is a binary", "search tree");
        assertEquals(5, search("binary   search", "j1").videos().get(0).matches().get(0).seconds());
    }

    @Test
    void theQueryIsTextNotAPattern() throws IOException {
        captions(root.resolve("j1"), A, "T", "int x = a[0].b; call f(x)");
        assertEquals(1, search("f(x)", "j1").videos().size());
        assertTrue(search(".*", "j1").videos().isEmpty());
        assertTrue(search("\\E(", "j1").videos().isEmpty());
    }

    @Test
    void longTextIsCutAtWordsAndManyMatchesAreCountedNotAllListed() throws IOException {
        captions(root.resolve("j1"), A, "T", "word ".repeat(40) + "needle" + " word".repeat(40), "needle ".repeat(9));
        TranscriptSearch.VideoMatches v = search("needle", "j1").videos().get(0);
        assertEquals(10, v.total());
        assertEquals(TranscriptSearch.MAX_MATCHES_PER_VIDEO, v.matches().size());
        assertTrue(v.matches().get(0).before().startsWith("\u2026word "));
        assertTrue(v.matches().get(0).after().endsWith(" word\u2026"));
    }

    @Test
    void aVideoInTwoJobsIsSearchedOnceAndOddFilesAreIgnored() throws IOException {
        captions(root.resolve("new"), A, "T", "hello there");
        captions(root.resolve("old"), A, "T", "hello there");
        captions(root.resolve("old"), B, "U", "hello again");
        Files.writeString(root.resolve("old/captions/notes.vtt"), "hello");
        TranscriptSearch.Result r = search("hello", "new", "old", "missing");
        assertEquals(2, r.searched());
        assertEquals(List.of("new", "old"), r.videos().stream().map(TranscriptSearch.VideoMatches::jobId).toList());
        assertFalse(r.truncated());
    }

    @Test
    void overTheWebOnlyTheCallersOwnJobsAreSearched() throws Exception {
        String mine = "my-session-id-123456";
        JobStorage storage = new JobStorage(root);
        try (JobManager manager = new JobManager((job, attempt, ctx) -> { }, JobManager.Limits.defaults())) {
            String id = manager.create(mine, new JobManager.NewJob("https://youtu.be/" + A, "T", "Video",
                    DownloadOptions.defaults(), "Transcript", "")).id();
            captions(storage.jobDir(JobStorage.keyOf(mine), id), A, "Mine", "a secret word");
            MockMvc mvc = MockMvcBuilders.standaloneSetup(
                            new TranscriptSearchController(manager, storage, new ClientLimits(30, 10, false)))
                    .setControllerAdvice(new ApiExceptionHandler()).build();

            MockHttpServletResponse ok = call(mvc, mine, "secret");
            assertEquals(200, ok.getStatus());
            assertTrue(ok.getContentAsString().contains("\"title\":\"Mine\""), ok.getContentAsString());
            assertTrue(call(mvc, "someone-elses-id-1234", "secret").getContentAsString().contains("\"videos\":[]"));
            assertEquals(400, call(mvc, mine, " a ").getStatus());
            assertEquals(400, call(mvc, mine, "x".repeat(101)).getStatus());
            assertEquals(400, mvc.perform(get("/api/transcripts/search").param("q", "secret")).andReturn()
                    .getResponse().getStatus());

            int status = 200;
            for (int i = 0; i < 40 && status == 200; i++) {
                status = call(mvc, mine, "secret").getStatus();
            }
            assertEquals(429, status);
        }
    }

    private static MockHttpServletResponse call(MockMvc mvc, String session, String query) throws Exception {
        return mvc.perform(get("/api/transcripts/search").param("q", query)
                .header(TranscriptSearchController.SESSION_HEADER, session)).andReturn().getResponse();
    }
}
