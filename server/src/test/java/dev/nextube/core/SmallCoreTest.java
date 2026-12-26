package dev.nextube.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class SmallCoreTest {

    @Test
    void durations() {
        assertEquals("--:--", Formatting.duration(null));
        assertEquals("0:00", Formatting.duration(0));
        assertEquals("1:05", Formatting.duration(65));
        assertEquals("59:59", Formatting.duration(3599.9));
        assertEquals("1:00:00", Formatting.duration(3600));
        assertEquals("2:03:04", Formatting.duration(7384));
    }

    @Test
    void uploadDates() {
        assertEquals("2026-03-07", Formatting.uploadDate("20260307"));
        assertEquals("", Formatting.uploadDate("2026-03-07"));
        assertEquals("", Formatting.uploadDate(null));
        assertEquals("", Formatting.uploadDate("2026030a"));
    }

    @Test
    void ytDlpErrorsAreClassified() {
        assertEquals(ReasonCode.PRIVATE, YtDlpErrors.classify("ERROR: [youtube] x: Private video. Sign in if you've been granted access"));
        assertEquals(ReasonCode.AGE_RESTRICTED, YtDlpErrors.classify("ERROR: Sign in to confirm your age"));
        assertEquals(ReasonCode.MEMBERS_ONLY, YtDlpErrors.classify("ERROR: This video is available to this channel's members-only"));
        assertEquals(ReasonCode.BLOCKED, YtDlpErrors.classify("ERROR: unable to download: HTTP Error 429: Too Many Requests"));
        assertEquals(ReasonCode.BLOCKED, YtDlpErrors.classify("ERROR: Sign in to confirm you\u2019re not a bot"));
        assertEquals(ReasonCode.UNAVAILABLE, YtDlpErrors.classify("ERROR: [youtube] x: Video unavailable"));
        assertEquals(ReasonCode.UNAVAILABLE,
                YtDlpErrors.classify("ERROR: [youtube] x: This video is unavailable"));
        assertEquals(ReasonCode.UNAVAILABLE, YtDlpErrors.classify("This video has been removed by the uploader"));
        assertEquals(ReasonCode.ERROR, YtDlpErrors.classify("something odd"));
        assertEquals(ReasonCode.ERROR, YtDlpErrors.classify(""));
        assertEquals(ReasonCode.ERROR, YtDlpErrors.classify(null));
    }

    @Test
    void toolVersions() {
        assertEquals("2026.03.17", ToolVersions.ytDlp("2026.03.17\n"));
        assertNull(ToolVersions.ytDlp("  \n"));
        assertNull(ToolVersions.ytDlp(null));
        assertEquals("7.1", ToolVersions.ffmpeg("ffmpeg version 7.1 Copyright (c) 2000-2024 the FFmpeg developers\nbuilt with gcc"));
        assertEquals("n6.0-5", ToolVersions.ffmpeg("ffmpeg version n6.0-5 Copyright"));
        assertNull(ToolVersions.ffmpeg("not ffmpeg"));
        assertNull(ToolVersions.ffmpeg(null));
        assertEquals("2.1.4", ToolVersions.deno("deno 2.1.4 (stable, release, x86_64-pc-windows-msvc)\nv8 13.0.245.12\ntypescript 5.6.2"));
        assertNull(ToolVersions.deno("not deno"));
        assertNull(ToolVersions.deno(null));
        assertEquals("5.3.4", ToolVersions.tesseract("tesseract 5.3.4\n leptonica-1.82.0"));
        assertEquals("5.4.0", ToolVersions.tesseract("tesseract v5.4.0.20240606\n").substring(0, 5));
    }

    @Test
    void reasonCodesHaveStableApiValues() {
        assertEquals("invalid_url", ReasonCode.INVALID_URL.code());
        assertEquals(400, ReasonCode.INVALID_URL.httpStatus());
        assertEquals("blocked", ReasonCode.BLOCKED.code());
        assertEquals(503, ReasonCode.BLOCKED.httpStatus());
    }
}
