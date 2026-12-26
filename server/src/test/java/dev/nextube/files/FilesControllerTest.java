package dev.nextube.files;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import dev.nextube.api.ApiExceptionHandler;
import dev.nextube.storage.DownloadLinks;
import dev.nextube.storage.DownloadLinks.Kind;
import dev.nextube.storage.DownloadLinks.Target;
import dev.nextube.storage.JobStorage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Signed links through the web layer, where the way a ZIP is written matters. */
class FilesControllerTest {

    private static final String KEY = JobStorage.keyOf("a-session-id-for-tests");

    @TempDir
    Path root;

    private DownloadLinks links;
    private MockMvc mvc;

    @BeforeEach
    void setUp() throws Exception {
        JobStorage storage = new JobStorage(root);
        links = new DownloadLinks("a-secret-of-enough-length".getBytes(StandardCharsets.UTF_8), Clock.systemUTC(),
                Duration.ofMinutes(10));
        // fetching by link never asks the job manager
        mvc = MockMvcBuilders.standaloneSetup(new FilesController(null, storage, links))
                .setControllerAdvice(new ApiExceptionHandler()).build();
        Path files = Files.createDirectories(storage.filesDir(KEY, "job1").resolve("Course"));
        Files.writeString(files.resolve("1.txt"), "first");
        Files.writeString(files.resolve("2.txt"), "second");
    }

    private MockHttpServletResponse fetch(Target target) throws Exception {
        return mvc.perform(get("/api/files/" + links.sign(target))).andReturn().getResponse();
    }

    @Test
    void allFilesArriveAsOneZip() throws Exception {
        MockHttpServletResponse response = fetch(new Target(Kind.ZIP, KEY, "job1", ""));

        assertEquals(200, response.getStatus());
        assertEquals("application/octet-stream", response.getContentType());
        assertTrue(response.getHeader("Content-Disposition").contains("nextube-job1.zip"));
        assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
        assertEquals("private, no-store", response.getHeader("Cache-Control"));
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            assertEquals("Course/1.txt", zip.getNextEntry().getName());
            assertArrayEquals("first".getBytes(StandardCharsets.UTF_8), zip.readAllBytes());
            assertEquals("Course/2.txt", zip.getNextEntry().getName());
            assertArrayEquals("second".getBytes(StandardCharsets.UTF_8), zip.readAllBytes());
            assertNull(zip.getNextEntry());
        }
    }

    @Test
    void oneFileArrivesAsItIs() throws Exception {
        MockHttpServletResponse response = fetch(new Target(Kind.FILE, KEY, "job1", "Course/2.txt"));
        assertEquals(200, response.getStatus());
        assertEquals("second", response.getContentAsString());
    }

    @Test
    void aZipOfNothingAndABadLinkAreNotFound() throws Exception {
        assertEquals(404, fetch(new Target(Kind.ZIP, KEY, "job2", "")).getStatus());
        assertEquals(404, mvc.perform(get("/api/files/not-a-link")).andReturn().getResponse().getStatus());
    }
}
