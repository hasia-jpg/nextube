package dev.nextube.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class JobStorageTest {

    private static final String SESSION = "3f0c9a52-7b1e-4d1a-9c55-0e6a1f2b7c10";
    private static final String KEY = JobStorage.keyOf(SESSION);
    private static final String OTHER_KEY = JobStorage.keyOf("a-different-session-id-123456");
    private static final String JOB = "abc123def456";

    private static JobStorage storage() throws IOException {
        return new JobStorage(Files.createTempDirectory("nextube-storage").resolve("sessions"));
    }

    private static Path write(Path file, int bytes) throws IOException {
        Files.createDirectories(file.getParent());
        Files.write(file, new byte[bytes]);
        return file;
    }

    @Test
    void theFolderKeyIsAOneWayHashOfTheSession() {
        assertTrue(KEY.matches("^[0-9a-f]{32}$"));
        assertEquals(KEY, JobStorage.keyOf(SESSION));
        assertNotEquals(KEY, OTHER_KEY);
        assertFalse(KEY.contains(SESSION.substring(0, 8)));
    }

    @Test
    void foldersAreOnlyBuiltFromValidKeysAndIds() throws IOException {
        JobStorage s = storage();
        assertTrue(s.jobDir(KEY, JOB).startsWith(s.root()));
        for (String badKey : new String[] {null, "", "../..", KEY.toUpperCase(), KEY + "0", "short", KEY.substring(1) + "/"}) {
            assertThrows(IllegalArgumentException.class, () -> s.jobDir(badKey, JOB), String.valueOf(badKey));
        }
        for (String badId : new String[] {null, "", "..", "a/b", "a\\b", "a b", "x".repeat(33), "a.b"}) {
            assertThrows(IllegalArgumentException.class, () -> s.jobDir(KEY, badId), String.valueOf(badId));
        }
    }

    @Test
    void listsFinishedFilesOnly() throws IOException {
        JobStorage s = storage();
        Path files = s.filesDir(KEY, JOB);
        write(files.resolve("Playlist/002 - B.srt"), 5);
        write(files.resolve("Playlist/001 - A [id].mp3"), 100);
        write(files.resolve("Playlist/001 - A [id].mp3.part"), 7);
        write(files.resolve("Playlist/.hidden"), 7);
        write(files.resolve("Playlist/x.ytdl"), 7);
        write(files.resolve("Playlist/y.temp.mp4"), 7);
        write(files.resolve(".cache/inside-hidden-folder.mp3"), 7);
        write(files.resolve("top.mp4"), 50);
        Files.createDirectories(files.resolve("Empty folder"));

        List<StoredFile> listed = s.listFiles(KEY, JOB);
        assertEquals(List.of("Playlist/001 - A [id].mp3", "Playlist/002 - B.srt", "top.mp4"),
                listed.stream().map(StoredFile::path).toList());
        assertEquals("001 - A [id].mp3", listed.get(0).name());
        assertEquals(100, listed.get(0).size());
        assertTrue(listed.get(0).modifiedAt().isAfter(Instant.now().minusSeconds(60)));
        assertTrue(s.listFiles(KEY, "nothinghere1").isEmpty());
    }

    @Test
    void resolvesARealFileAndRefusesEveryEscape() throws IOException {
        JobStorage s = storage();
        Path inside = write(s.filesDir(KEY, JOB).resolve("Playlist/a b [x].mp3"), 10);
        Path secret = write(s.jobDir(KEY, JOB).resolve("archive.txt"), 10);      // a sibling of files/
        write(s.filesDir(OTHER_KEY, JOB).resolve("theirs.mp3"), 10);             // another owner's file

        assertEquals(inside.toRealPath(), s.resolveFile(KEY, JOB, "Playlist/a b [x].mp3").orElseThrow());

        String[] attempts = {
                null, "", "/", "/etc/passwd", "../archive.txt", "Playlist/../../archive.txt", "..", ".",
                "Playlist/..", "./Playlist/a b [x].mp3", "Playlist//a b [x].mp3", "Playlist/a b [x].mp3/",
                "Playlist\\a b [x].mp3", "..\\archive.txt", "Playlist/a b [x].mp3\0", "Playlist",
                "nothing.mp3", "../" + OTHER_KEY + "/" + JOB + "/files/theirs.mp3"};
        for (String attempt : attempts) {
            assertEquals(Optional.empty(), s.resolveFile(KEY, JOB, attempt), String.valueOf(attempt));
        }
        assertTrue(Files.exists(secret));
    }

    @Test
    void refusesHiddenAndPartialFiles() throws IOException {
        JobStorage s = storage();
        Path files = s.filesDir(KEY, JOB);
        write(files.resolve(".secret"), 1);
        write(files.resolve("a.part"), 1);
        write(files.resolve("dir/.hidden/b.mp3"), 1);
        assertTrue(s.resolveFile(KEY, JOB, ".secret").isEmpty());
        assertTrue(s.resolveFile(KEY, JOB, "a.part").isEmpty());
        assertTrue(s.resolveFile(KEY, JOB, "dir/.hidden/b.mp3").isEmpty());
    }

    @Test
    void aSymlinkCannotLeadOutOfTheFilesFolder() throws IOException {
        JobStorage s = storage();
        Path files = s.filesDir(KEY, JOB);
        Files.createDirectories(files);
        Path outsideDir = Files.createTempDirectory("nextube-outside");
        Path outsideFile = write(outsideDir.resolve("secret.txt"), 20);
        try {
            Files.createSymbolicLink(files.resolve("link.txt"), outsideFile);
            Files.createSymbolicLink(files.resolve("linkdir"), outsideDir);
        } catch (UnsupportedOperationException | IOException e) {
            return; // this system does not allow symbolic links (for example Windows without the right)
        }
        assertTrue(s.resolveFile(KEY, JOB, "link.txt").isEmpty());
        assertTrue(s.resolveFile(KEY, JOB, "linkdir/secret.txt").isEmpty());
        assertTrue(s.listFiles(KEY, JOB).isEmpty()); // links are not listed either
    }

    @Test
    void measuresJobOwnerAndTotalSizes() throws IOException {
        JobStorage s = storage();
        write(s.filesDir(KEY, JOB).resolve("a.mp3"), 100);
        write(s.archiveFile(KEY, JOB), 10);
        write(s.filesDir(KEY, "secondjob0001").resolve("b.mp3"), 1000);
        write(s.filesDir(OTHER_KEY, JOB).resolve("c.mp3"), 5000);

        assertEquals(110, s.jobBytes(KEY, JOB));
        assertEquals(1110, s.ownerBytes(KEY));
        assertEquals(6110, s.totalBytes());
        assertEquals(0, s.jobBytes(KEY, "unknownjob001"));
        assertEquals(0, new JobStorage(Path.of("does-not-exist-" + System.nanoTime())).totalBytes());
    }

    @Test
    void deletingAJobRemovesItAndTidiesAnEmptyOwnerFolder() throws IOException {
        JobStorage s = storage();
        write(s.filesDir(KEY, JOB).resolve("a.mp3"), 1);
        write(s.filesDir(KEY, "secondjob0001").resolve("b.mp3"), 1);

        s.deleteJob(KEY, JOB);
        assertFalse(Files.exists(s.jobDir(KEY, JOB)));
        assertTrue(Files.exists(s.jobDir(KEY, "secondjob0001")));          // the other job is untouched
        assertTrue(Files.exists(s.root().resolve(KEY)));

        s.deleteJob(KEY, "secondjob0001");
        assertFalse(Files.exists(s.root().resolve(KEY)));                  // last job: owner folder goes too
        s.deleteJob(KEY, "neverexisted01");                                // nothing to delete is fine
    }

    @Test
    void deletingNeverFollowsALinkToSomewhereElse() throws IOException {
        JobStorage s = storage();
        Path files = s.filesDir(KEY, JOB);
        Files.createDirectories(files);
        Path outsideDir = Files.createTempDirectory("nextube-keep");
        Path precious = write(outsideDir.resolve("precious.txt"), 20);
        try {
            Files.createSymbolicLink(files.resolve("linkdir"), outsideDir);
        } catch (UnsupportedOperationException | IOException e) {
            return;
        }
        s.deleteJob(KEY, JOB);
        assertFalse(Files.exists(s.jobDir(KEY, JOB)));
        assertTrue(Files.exists(precious), "a file outside the job folder must survive");
    }

    @Test
    void listsJobFoldersAndIgnoresJunk() throws IOException {
        JobStorage s = storage();
        write(s.filesDir(KEY, JOB).resolve("a.mp3"), 1);
        write(s.filesDir(OTHER_KEY, "secondjob0001").resolve("b.mp3"), 1);
        Files.createDirectories(s.root().resolve("not-an-owner-key"));
        Files.createDirectories(s.root().resolve(KEY).resolve("bad id"));
        Files.write(s.root().resolve("stray-file.txt"), new byte[1]);

        List<JobStorage.JobDirectory> dirs = s.listJobDirs();
        assertEquals(2, dirs.size());
        assertTrue(dirs.stream().anyMatch(d -> d.ownerKey().equals(KEY) && d.jobId().equals(JOB)));
        assertTrue(dirs.stream().anyMatch(d -> d.ownerKey().equals(OTHER_KEY) && d.jobId().equals("secondjob0001")));
        assertTrue(dirs.stream().allMatch(d -> d.lastModified().isAfter(Instant.now().minusSeconds(60))));
        assertTrue(new JobStorage(Path.of("does-not-exist-" + System.nanoTime())).listJobDirs().isEmpty());
    }
}
