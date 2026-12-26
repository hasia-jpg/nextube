package dev.nextube.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import dev.nextube.api.ApiExceptionHandler;
import dev.nextube.api.ClientLimits;
import dev.nextube.core.DownloadLimits;
import dev.nextube.jobs.JobManager;
import dev.nextube.jobs.JobView;
import dev.nextube.jobs.JobsController;
import dev.nextube.storage.JobStorage;
import dev.nextube.storage.StorageQuota;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** A file from the person's own computer arrives as a finished job, so converting it needs nothing special. */
class UploadControllerTest {

    private static final String SESSION = "a-session-id-for-tests";
    private static final String KEY = JobStorage.keyOf(SESSION);
    private static final int MAX_FILE = 10;

    @TempDir
    Path root;

    private JobStorage storage;
    private JobManager manager;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        storage = new JobStorage(root);
        manager = new JobManager((job, attempt, ctx) -> { }, JobManager.Limits.defaults());
        mvc = mvc(new StorageQuota.Limits(0, 0));
    }

    @AfterEach
    void tearDown() {
        manager.close();
    }

    private MockMvc mvc(StorageQuota.Limits room) {
        DownloadLimits limits = new DownloadLimits(0, MAX_FILE, 0, 0);
        ClientLimits perAddress = new ClientLimits(100, 100, false);
        StorageQuota quota = new StorageQuota(storage, room);
        return MockMvcBuilders.standaloneSetup(new UploadController(manager, storage, quota, perAddress, limits),
                        new JobsController(manager, perAddress, quota, limits, storage))
                .setControllerAdvice(new ApiExceptionHandler()).build();
    }

    private MockHttpServletResponse upload(String name, byte[] body) throws Exception {
        return mvc.perform(post("/api/uploads").param("name", name).header("X-Nextube-Session", SESSION)
                .contentType(MediaType.APPLICATION_OCTET_STREAM).content(body)).andReturn().getResponse();
    }

    @Test
    void anUploadIsAFinishedJobThatCanBeConverted() throws Exception {
        assertEquals(201, upload("My talk.MP4", new byte[MAX_FILE]).getStatus());

        JobView job = manager.list(SESSION).get(0);
        assertEquals("completed", job.state());
        assertEquals("My talk", job.title());
        assertEquals("My talk.mp4", storage.listFiles(KEY, job.id()).get(0).path());

        String convert = "{\"type\":\"convert\",\"url\":\"\",\"sourceJobId\":\"" + job.id() + "\",\"files\":[\"My talk.mp4\"]}";
        assertEquals(201, mvc.perform(post("/api/jobs").header("X-Nextube-Session", SESSION)
                .contentType(MediaType.APPLICATION_JSON).content(convert)).andReturn().getResponse().getStatus());
    }

    @Test
    void aNameCannotLeaveTheJobFolder() throws Exception {
        assertEquals(201, upload("../../evil/..\\x:y.mp3", new byte[1]).getStatus());
        String path = storage.listFiles(KEY, manager.list(SESSION).get(0).id()).get(0).path();
        assertFalse(path.contains("/") || path.contains("\\") || path.startsWith("."), path);
    }

    @Test
    void whatCannotBeConvertedIsRefusedAndLeavesNothingBehind() throws Exception {
        for (String name : List.of("notes.txt", "playlist.m3u8", "mp4", "")) {
            assertEquals(400, upload(name, new byte[1]).getStatus(), name);
        }
        assertEquals(400, upload("empty.mp4", new byte[0]).getStatus());
        MockHttpServletResponse tooBig = upload("big.mp4", new byte[MAX_FILE + 1]);
        assertEquals(429, tooBig.getStatus());
        assertTrue(tooBig.getContentAsString().contains("too large"), tooBig.getContentAsString());
        assertTrue(manager.list(SESSION).isEmpty());
        assertEquals(List.of(), storage.listJobDirs());
    }

    @Test
    void aFullStorageOrAMissingSessionIsRefused() throws Exception {
        upload("one.mp4", new byte[MAX_FILE]);
        mvc = mvc(new StorageQuota.Limits(MAX_FILE, 0));
        assertEquals(429, upload("two.mp4", new byte[1]).getStatus());
        assertEquals(400, mvc.perform(post("/api/uploads").param("name", "a.mp4").content(new byte[1]))
                .andReturn().getResponse().getStatus());
    }
}
