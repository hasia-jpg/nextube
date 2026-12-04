import unittest
from pathlib import Path

from nextube_core.errors import classify_error
from nextube_core.ydl_opts import build_ydl_opts, output_template, with_defaults


class ErrorTests(unittest.TestCase):
    def test_known_errors(self):
        cases = {
            "ERROR: Sign in to confirm your age": "age restricted",
            "HTTP Error 429: Too Many Requests": "limiting requests",
            "ERROR: Private video. Sign in if you've been granted access": "private",
            "Join this channel to get access to members-only content": "channel members",
            "Video unavailable": "unavailable",
            "HTTP Error 403: Forbidden": "403",
            "ffmpeg not found": "Media processing",
        }
        for message, expected in cases.items():
            reason, fix = classify_error(message)
            self.assertIn(expected.lower(), reason.lower(), message)
            self.assertTrue(fix)

    def test_default(self):
        reason, fix = classify_error("something odd")
        self.assertIn("unexpectedly", reason)


class OptsTests(unittest.TestCase):
    base = Path("/data/library/local")

    def test_defaults_video(self):
        o = build_ydl_opts({}, kind="video", source_name="Intro", base_dir=self.base)
        self.assertEqual(o["format"], "bv*+ba/b")
        self.assertTrue(o["noplaylist"])
        self.assertEqual(o["merge_output_format"], "mp4")
        self.assertNotIn("postprocessors", o)
        self.assertTrue(o["outtmpl"].endswith("/%(title)s [%(id)s].%(ext)s"))
        self.assertTrue(o["continuedl"])

    def test_playlist_with_subs_and_embeds(self):
        o = build_ydl_opts(
            {"quality": "720p", "subtitle_langs": ["en", "es"], "include_auto_subs": False,
             "embed_chapters": True, "embed_tags": True, "speed_limit": "2M",
             "range_start": 3, "range_end": 10},
            kind="playlist", source_name="Bro Code: Java", base_dir=self.base,
            archive_file=Path("/data/archive/PL1.txt"),
        )
        self.assertEqual(o["format"], "bv*[height<=720]+ba/b[height<=720]")
        self.assertFalse(o["noplaylist"])
        self.assertTrue(o["writesubtitles"])
        self.assertFalse(o["writeautomaticsub"])
        self.assertEqual(o["subtitleslangs"], ["en", "es"])
        keys = [p["key"] for p in o["postprocessors"]]
        self.assertEqual(keys, ["FFmpegSubtitlesConvertor", "FFmpegMetadata", "EmbedThumbnail"])
        self.assertEqual(o["ratelimit"], 2 * 1024 * 1024)
        self.assertEqual(o["playlist_items"], "3-10")
        self.assertEqual(o["download_archive"], str(Path("/data/archive/PL1.txt")))
        self.assertIn("%(playlist_index)03d", o["outtmpl"])
        self.assertIn("Bro Code Java", o["outtmpl"])

    def test_open_ended_range(self):
        o = build_ydl_opts({"range_start": 5}, kind="playlist", source_name="x", base_dir=self.base)
        self.assertEqual(o["playlist_items"], "5-")
        o = build_ydl_opts({"range_start": 5}, kind="video", source_name="x", base_dir=self.base)
        self.assertNotIn("playlist_items", o)

    def test_audio_only(self):
        o = build_ydl_opts({"audio_only": True, "audio_format": "m4a", "subtitle_langs": ["en"]},
                           kind="playlist", source_name="Talks", base_dir=self.base)
        self.assertEqual(o["format"], "bestaudio/best")
        self.assertEqual(o["postprocessors"][0]["preferredcodec"], "m4a")
        self.assertNotIn("writesubtitles", o)
        self.assertIn("(audio)", o["outtmpl"])

    def test_selected_ids_filter(self):
        o = build_ydl_opts({"selected_ids": ["a", "b"]}, kind="playlist", source_name="x", base_dir=self.base)
        f = o["match_filter"]
        self.assertIsNone(f({"id": "a"}, incomplete=False))
        self.assertEqual(f({"id": "z"}, incomplete=False), "Not selected")

    def test_skip_downloaded_off_and_extras(self):
        o = build_ydl_opts({"skip_downloaded": False}, kind="video", source_name="x", base_dir=self.base,
                           archive_file=Path("/a.txt"), cookies_file=Path("/c.txt"), proxy="socks5://p:1")
        self.assertNotIn("download_archive", o)
        self.assertEqual(o["cookiefile"], str(Path("/c.txt")))
        self.assertEqual(o["proxy"], "socks5://p:1")

    def test_percent_in_path_is_escaped(self):
        t = output_template(Path("/data/100%"), "x", "video", False)
        self.assertIn("100%%", t)

    def test_with_defaults_ignores_unknown(self):
        self.assertNotIn("evil", with_defaults({"evil": 1}))


if __name__ == "__main__":
    unittest.main()
