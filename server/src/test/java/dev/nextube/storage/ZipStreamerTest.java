package dev.nextube.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;

class ZipStreamerTest {

    private static final String KEY = JobStorage.keyOf("3f0c9a52-7b1e-4d1a-9c55-0e6a1f2b7c10");
    private static final String JOB = "abc123def456";

    private static JobStorage storage() throws IOException {
        return new JobStorage(Files.createTempDirectory("nextube-zip").resolve("sessions"));
    }

    private static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private static Map<String, String> read(byte[] zipBytes) throws IOException {
        Map<String, String> entries = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                entries.put(entry.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return entries;
    }

    @Test
    void zipsFinishedFilesWithTheirFolderStructure() throws IOException {
        JobStorage s = storage();
        Path files = s.filesDir(KEY, JOB);
        write(files.resolve("Playlist/001 - A.mp3"), "audio-one");
        write(files.resolve("Playlist/002 - 日本語 🐍.srt"), "subtitles");
        write(files.resolve("top.mp4"), "video");
        write(files.resolve("Playlist/001 - A.mp3.part"), "partial");
        write(files.resolve(".hidden"), "hidden");
        write(s.archiveFile(KEY, JOB), "archive entries");        // outside files/, never included

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int written = ZipStreamer.write(s, KEY, JOB, out);

        Map<String, String> entries = read(out.toByteArray());
        assertEquals(3, written);
        assertEquals(List.of("Playlist/001 - A.mp3", "Playlist/002 - 日本語 🐍.srt", "top.mp4"),
                List.copyOf(entries.keySet()));
        assertEquals("audio-one", entries.get("Playlist/001 - A.mp3"));
        assertEquals("subtitles", entries.get("Playlist/002 - 日本語 🐍.srt"));
        assertEquals("video", entries.get("top.mp4"));
    }

    @Test
    void anEmptyJobGivesAValidEmptyZip() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertEquals(0, ZipStreamer.write(storage(), KEY, JOB, out));
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(out.toByteArray()))) {
            assertNull(in.getNextEntry());
        }
    }

    @Test
    void largeContentSurvives() throws IOException {
        JobStorage s = storage();
        byte[] big = new byte[3_000_000];
        new java.util.Random(42).nextBytes(big);
        Path file = s.filesDir(KEY, JOB).resolve("big.bin");
        Files.createDirectories(file.getParent());
        Files.write(file, big);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ZipStreamer.write(s, KEY, JOB, out);
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(out.toByteArray()))) {
            assertEquals("big.bin", in.getNextEntry().getName());
            assertArrayEquals(big, in.readAllBytes());
        }
    }
}
