package dev.nextube.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nextube.core.YoutubeUrl.Kind;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Ported from reference/python-server/tests/test_errors_opts.py (OptsTests) and schemas.py rules. */
class DownloadArgsTest {

    private static final Path BASE = Path.of("/data/library/local");

    private static List<String> build(DownloadOptions o, Kind kind, String name) {
        return DownloadArgs.build(o, kind, name, BASE, null, null, null);
    }

    /** The value that follows a flag, or null when the flag is absent. */
    private static String valueOf(List<String> args, String flag) {
        int i = args.indexOf(flag);
        return i < 0 ? null : args.get(i + 1);
    }

    private static DownloadOptions withAudio(boolean audioOnly, String audioFormat, List<String> langs) {
        return new DownloadOptions(null, audioOnly, audioFormat, langs, null, null, null, null, null,
                null, null, null, null, null, null, null, null);
    }

    @Test
    void defaultsForVideo() {
        List<String> a = build(DownloadOptions.defaults(), Kind.VIDEO, "Intro");
        assertEquals("bv*+ba/b", valueOf(a, "-f"));
        assertTrue(a.contains("--no-playlist"));
        assertFalse(a.contains("--yes-playlist"));
        assertEquals("mp4", valueOf(a, "--merge-output-format"));
        assertTrue(valueOf(a, "-o").endsWith("/%(title)s [%(id)s].%(ext)s"));
        assertTrue(a.contains("--continue"));
        for (String flag : List.of("--embed-chapters", "--embed-metadata", "--embed-thumbnail",
                "--write-subs", "--limit-rate", "--playlist-items", "--match-filters", "--dateafter",
                "--download-archive", "--cookies", "--proxy", "-x")) {
            assertFalse(a.contains(flag), flag);
        }
    }

    @Test
    void playlistWithSubsAndEmbeds() {
        DownloadOptions o = new DownloadOptions("720p", null, null, List.of("en", "es"), false, true, true,
                "2M", null, null, null, 3, 10, null, null, null, null);
        List<String> a = DownloadArgs.build(o, Kind.PLAYLIST, "Bro Code: Java", BASE,
                Path.of("/data/archive/PL1.txt"), null, null);
        assertEquals("bv*[height<=720]+ba/b[height<=720]", valueOf(a, "-f"));
        assertTrue(a.contains("--yes-playlist"));
        assertTrue(a.contains("--write-subs"));
        assertFalse(a.contains("--write-auto-subs"));
        assertEquals("en,es", valueOf(a, "--sub-langs"));
        assertEquals("srt", valueOf(a, "--convert-subs"));
        assertTrue(a.contains("--embed-chapters"));
        assertTrue(a.contains("--embed-metadata"));
        assertTrue(a.contains("--embed-thumbnail"));
        assertEquals(String.valueOf(2 * 1024 * 1024), valueOf(a, "--limit-rate"));
        assertEquals("3-10", valueOf(a, "--playlist-items"));
        assertEquals(Path.of("/data/archive/PL1.txt").toString(), valueOf(a, "--download-archive"));
        assertTrue(valueOf(a, "-o").contains("%(playlist_index)03d"));
        assertTrue(valueOf(a, "-o").contains("Bro Code Java"));
    }

    @Test
    void coverArtAndTagsAreSeparate() {
        List<String> coverOnly = build(embeds(false, true), Kind.VIDEO, "x");
        assertTrue(coverOnly.contains("--embed-thumbnail"));
        assertFalse(coverOnly.contains("--embed-metadata"));

        List<String> tagsOnly = build(embeds(true, false), Kind.VIDEO, "x");
        assertFalse(tagsOnly.contains("--embed-thumbnail"));
        assertTrue(tagsOnly.contains("--embed-metadata"));

        // a client that does not know embedCover keeps getting both
        assertTrue(build(embeds(true, null), Kind.VIDEO, "x").contains("--embed-thumbnail"));
    }

    private static DownloadOptions embeds(Boolean tags, Boolean cover) {
        return new DownloadOptions(null, null, null, null, null, null, tags, null, null, null, null, null, null,
                null, null, null, cover);
    }

    @Test
    void autoSubsFollowTheOption() {
        DownloadOptions o = new DownloadOptions(null, null, null, List.of("en"), null, null, null, null,
                null, null, null, null, null, null, null, null, null);
        assertTrue(build(o, Kind.VIDEO, "x").contains("--write-auto-subs"));
    }

    @Test
    void openEndedRangeOnlyForPlaylists() {
        DownloadOptions o = new DownloadOptions(null, null, null, null, null, null, null, null, null,
                null, null, 5, null, null, null, null, null);
        assertEquals("5-", valueOf(build(o, Kind.PLAYLIST, "x"), "--playlist-items"));
        assertFalse(build(o, Kind.VIDEO, "x").contains("--playlist-items"));
        DownloadOptions endOnly = new DownloadOptions(null, null, null, null, null, null, null, null,
                null, null, null, null, 8, null, null, null, null);
        assertEquals("1-8", valueOf(build(endOnly, Kind.CHANNEL, "x"), "--playlist-items"));
    }

    @Test
    void audioOnly() {
        List<String> a = build(withAudio(true, "m4a", List.of("en")), Kind.PLAYLIST, "Talks");
        assertEquals("bestaudio/best", valueOf(a, "-f"));
        assertTrue(a.contains("-x"));
        assertEquals("m4a", valueOf(a, "--audio-format"));
        assertFalse(a.contains("--write-subs"));
        assertFalse(a.contains("--merge-output-format"));
        assertTrue(valueOf(a, "-o").contains("(audio)"));
    }

    @Test
    void selectedIdsBecomeOneMatchFilter() {
        DownloadOptions o = new DownloadOptions(null, null, null, null, null, null, null, null, null,
                null, List.of("a", "b-2"), null, null, null, null, null, null);
        assertEquals("id ~= \"^(?:a|b-2)$\"", valueOf(build(o, Kind.PLAYLIST, "x"), "--match-filters"));
        DownloadOptions none = new DownloadOptions(null, null, null, null, null, null, null, null, null,
                null, List.of(), null, null, null, null, null, null);
        assertFalse(build(none, Kind.PLAYLIST, "x").contains("--match-filters"));
    }

    @Test
    void sinceDateBecomesDateAfter() {
        DownloadOptions o = new DownloadOptions(null, null, null, null, null, null, null, null, null,
                null, null, null, null, "2026-03-07", null, null, null);
        assertEquals("20260307", valueOf(build(o, Kind.CHANNEL, "x"), "--dateafter"));
    }

    @Test
    void playlistsAndChannelsPauseBetweenVideosButASingleVideoDoesNot() {
        for (Kind kind : List.of(Kind.PLAYLIST, Kind.CHANNEL)) {
            List<String> a = build(DownloadOptions.defaults(), kind, "x");
            assertEquals("3", valueOf(a, "--sleep-interval"), kind.toString());
            assertEquals("8", valueOf(a, "--max-sleep-interval"), kind.toString());
        }
        List<String> single = build(DownloadOptions.defaults(), Kind.VIDEO, "x");
        assertFalse(single.contains("--sleep-interval"));
        assertFalse(single.contains("--max-sleep-interval"));
    }

    @Test
    void skipDownloadedOffAndExtras() {
        DownloadOptions o = new DownloadOptions(null, null, null, null, null, null, null, null, null,
                false, null, null, null, null, null, null, null);
        List<String> a = DownloadArgs.build(o, Kind.VIDEO, "x", BASE, Path.of("/a.txt"),
                Path.of("/c.txt"), "socks5://p:1");
        assertFalse(a.contains("--download-archive"));
        assertEquals(Path.of("/c.txt").toString(), valueOf(a, "--cookies"));
        assertEquals("socks5://p:1", valueOf(a, "--proxy"));
    }

    @Test
    void archiveUsedByDefaultWhenGiven() {
        List<String> a = DownloadArgs.build(DownloadOptions.defaults(), Kind.PLAYLIST, "x", BASE,
                Path.of("/a.txt"), null, null);
        assertEquals(Path.of("/a.txt").toString(), valueOf(a, "--download-archive"));
    }

    @Test
    void percentInPathIsEscaped() {
        String t = DownloadArgs.outputTemplate(Path.of("/data/100%"), "x", Kind.VIDEO, false);
        assertTrue(t.contains("100%%"));
    }

    @Test
    void sourceNameCannotEscapeTheLibraryFolder() {
        String t = DownloadArgs.outputTemplate(BASE, "../../etc", Kind.VIDEO, false);
        assertTrue(t.startsWith(BASE.resolve("etc").toString()), t);
    }

    @Test
    void emptyJsonMeansDefaults() {
        DownloadOptions o = DownloadOptions.defaults();
        assertEquals("best", o.quality());
        assertFalse(o.audioOnly());
        assertEquals("mp3", o.audioFormat());
        assertTrue(o.subtitleLangs().isEmpty());
        assertTrue(o.includeAutoSubs());
        assertEquals(3, (int) o.retryPasses());
        assertTrue(o.skipDownloaded());
        assertEquals("1080p · MP4", new DownloadOptions("1080p", null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null).formatLabel());
    }

    /** Builds options from a list of 16 values in record order; null means "not sent". */
    private static DownloadOptions opts(Object... v) {
        return new DownloadOptions((String) v[0], (Boolean) v[1], (String) v[2], (List<String>) v[3],
                (Boolean) v[4], (Boolean) v[5], (Boolean) v[6], (String) v[7], (Integer) v[8],
                (Boolean) v[9], (List<String>) v[10], (Integer) v[11], (Integer) v[12], (String) v[13],
                (Boolean) v[14], (Boolean) v[15], null);
    }

    private static void rejected(String why, Runnable construct) {
        NextubeException e = assertThrows(NextubeException.class, construct::run, why);
        assertEquals(ReasonCode.INVALID_OPTIONS, e.reason(), why);
        assertFalse(e.getMessage().isBlank(), why);
    }

    @Test
    @SuppressWarnings("unchecked")
    void invalidOptionsAreRejectedWithTheirOwnCode() {
        Object[] none = new Object[16];
        java.util.function.BiConsumer<Integer, Object> check = (index, value) -> {
            Object[] v = none.clone();
            v[index] = value;
            rejected("field " + index + " = " + value, () -> opts(v));
        };
        check.accept(0, "4k");                 // quality
        check.accept(2, "wav");                // audioFormat
        check.accept(3, List.of("e"));         // language too short
        check.accept(3, List.of("en;rm"));     // language with odd characters
        check.accept(3, List.of("aa", "bb", "cc", "dd", "ee", "ff", "gg", "hh", "ii", "jj", "kk"));
        check.accept(7, "2G");                 // speed limit unit
        check.accept(8, 0);                    // retryPasses low
        check.accept(8, 11);                   // retryPasses high
        check.accept(10, List.of("a b"));      // video id
        check.accept(11, 0);                   // rangeStart
        check.accept(12, 0);                   // rangeEnd
        check.accept(13, "2026-13-40");        // not a real date
        check.accept(13, "yesterday");
        Object[] backwards = none.clone();
        backwards[11] = 5;
        backwards[12] = 3;
        rejected("rangeEnd before rangeStart", () -> opts(backwards));
    }

    @Test
    void blankSpeedLimitMeansNoLimit() {
        Object[] v = new Object[16];
        v[7] = "  ";
        assertEquals(null, opts(v).speedLimit());
    }

    @Test
    void limitsAddCapsAndShareOneMatchFilterWithTheSelection() {
        DownloadLimits limits = new DownloadLimits(100, 1_073_741_824L, 7200, 0);
        DownloadOptions withIds = new DownloadOptions(null, null, null, null, null, null, null, null, null,
                null, List.of("a", "b"), null, null, null, null, null, null);
        List<String> a = DownloadArgs.build(withIds, Kind.PLAYLIST, "x", BASE, null, null, null, limits);
        assertEquals("id ~= \"^(?:a|b)$\" & duration <=? 7200 & !is_live", valueOf(a, "--match-filters"));
        assertEquals(1, a.stream().filter("--match-filters"::equals).count()); // never two flags: they would be OR
        assertEquals("100", valueOf(a, "--max-downloads"));
        assertEquals("1073741824", valueOf(a, "--max-filesize"));

        List<String> noIds = DownloadArgs.build(DownloadOptions.defaults(), Kind.VIDEO, "x", BASE, null, null,
                null, limits);
        assertEquals("duration <=? 7200 & !is_live", valueOf(noIds, "--match-filters"));
    }

    @Test
    void unlimitedAddsNothingExtra() {
        List<String> a = DownloadArgs.build(DownloadOptions.defaults(), Kind.PLAYLIST, "x", BASE, null, null,
                null, DownloadLimits.unlimited());
        for (String flag : List.of("--max-downloads", "--max-filesize", "--match-filters")) {
            assertFalse(a.contains(flag), flag);
        }
        assertEquals(a, build(DownloadOptions.defaults(), Kind.PLAYLIST, "x"));
    }

    @Test
    void eachLimitIsIndependent() {
        List<String> onlyItems = DownloadArgs.build(DownloadOptions.defaults(), Kind.PLAYLIST, "x", BASE, null,
                null, null, new DownloadLimits(5, 0, 0, 0));
        assertEquals("5", valueOf(onlyItems, "--max-downloads"));
        assertFalse(onlyItems.contains("--max-filesize"));
        assertFalse(onlyItems.contains("--match-filters"));
    }
}
