package dev.nextube.storage;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class StorageQuotaTest {

    private static final String KEY = JobStorage.keyOf("session-one-aaaaaaaaaaaa");
    private static final String OTHER = JobStorage.keyOf("session-two-bbbbbbbbbbbb");

    private static JobStorage storage() throws IOException {
        JobStorage s = new JobStorage(Files.createTempDirectory("nextube-quota").resolve("sessions"));
        put(s.filesDir(KEY, "job000000001").resolve("a.bin"), 600);
        put(s.filesDir(OTHER, "job000000002").resolve("b.bin"), 900);
        return s;
    }

    private static void put(Path file, int bytes) throws IOException {
        Files.createDirectories(file.getParent());
        Files.write(file, new byte[bytes]);
    }

    @Test
    void refusesAVisitorWhoseFolderIsFull() throws IOException {
        StorageQuota quota = new StorageQuota(storage(), new StorageQuota.Limits(500, 100_000));
        NextubeException e = assertThrows(NextubeException.class, () -> quota.checkRoom(KEY));
        assertEquals(ReasonCode.LIMIT_REACHED, e.reason());
        assertTrue(e.getMessage().contains("Your storage is full"));
    }

    @Test
    void otherVisitorsAreNotAffectedByOneFullFolder() throws IOException {
        StorageQuota quota = new StorageQuota(storage(), new StorageQuota.Limits(800, 100_000));
        assertThrows(NextubeException.class, () -> quota.checkRoom(OTHER));        // 900 >= 800
        assertDoesNotThrow(() -> quota.checkRoom(KEY));                              // 600 < 800
        assertDoesNotThrow(() -> quota.checkRoom(JobStorage.keyOf("a-brand-new-visitor-1234")));
    }

    @Test
    void refusesEveryoneWhenTheWholeAreaIsFull() throws IOException {
        StorageQuota quota = new StorageQuota(storage(), new StorageQuota.Limits(100_000, 1500));
        NextubeException e = assertThrows(NextubeException.class,
                () -> quota.checkRoom(JobStorage.keyOf("a-brand-new-visitor-1234")));
        assertEquals(ReasonCode.LIMIT_REACHED, e.reason());
        assertTrue(e.getMessage().contains("out of space"));
    }

    @Test
    void zeroMeansNoLimit() throws IOException {
        StorageQuota quota = new StorageQuota(storage(), new StorageQuota.Limits(0, 0));
        assertDoesNotThrow(() -> quota.checkRoom(KEY));
        assertDoesNotThrow(() -> quota.checkRoom(OTHER));
    }
}
