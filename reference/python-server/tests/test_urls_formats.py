import unittest

from nextube_core.formats import build_format_selector, format_label, parse_speed_limit
from nextube_core.urls import channel_tab_urls, classify_url, strip_channel_tab
from nextube_core.util import format_duration, format_eta, format_size, format_speed, safe_name

VID = "dQw4w9WgXcQ"
PL = "PLZPZq0r_RZOOkUQbat8LyQii36cJf2SWQ"


class UrlTests(unittest.TestCase):
    def test_video_forms(self):
        for raw in [
            f"https://www.youtube.com/watch?v={VID}",
            f"youtube.com/watch?v={VID}&t=30s",
            f"https://youtu.be/{VID}?si=abc",
            f"https://www.youtube.com/shorts/{VID}",
            f"https://www.youtube.com/live/{VID}",
            f"https://www.youtube.com/embed/{VID}",
            VID,
        ]:
            info = classify_url(raw)
            self.assertEqual((info.kind, info.id), ("video", VID), raw)
            self.assertEqual(info.url, f"https://www.youtube.com/watch?v={VID}")

    def test_playlist(self):
        for raw in [
            f"https://www.youtube.com/playlist?list={PL}",
            f"https://www.youtube.com/watch?v={VID}&list={PL}",
            f"https://youtu.be/{VID}?list={PL}",
        ]:
            info = classify_url(raw)
            self.assertEqual((info.kind, info.id), ("playlist", PL), raw)

    def test_mix_list_is_single_video(self):
        info = classify_url(f"https://www.youtube.com/watch?v={VID}&list=RDdQw4w9WgXcQ")
        self.assertEqual(info.kind, "video")

    def test_channels(self):
        self.assertEqual(classify_url("https://www.youtube.com/@BroCodez").kind, "channel")
        self.assertEqual(classify_url("https://www.youtube.com/@BroCodez/videos").url,
                         "https://www.youtube.com/@BroCodez")
        cid = "UC" + "a" * 22
        self.assertEqual(classify_url(f"https://www.youtube.com/channel/{cid}").id, cid)
        self.assertEqual(classify_url("https://www.youtube.com/c/BroCode").kind, "channel")
        self.assertEqual(classify_url("https://www.youtube.com/user/BroCode").kind, "channel")

    def test_rejects_other_hosts_and_junk(self):
        for raw in ["", "   ", "https://example.com/watch?v=" + VID,
                    "https://youtube.com.evil.com/watch?v=" + VID,
                    "http://localhost:8000/", "ftp://youtube.com/watch?v=" + VID,
                    "https://www.youtube.com/", "https://www.youtube.com/watch?v=short",
                    "https://www.youtube.com/playlist", "not a url at all"]:
            self.assertEqual(classify_url(raw).kind, "unknown", raw)

    def test_channel_tabs(self):
        base = "https://www.youtube.com/@BroCodez/videos"
        self.assertEqual(strip_channel_tab(base), "https://www.youtube.com/@BroCodez")
        self.assertEqual([t for t, _ in channel_tab_urls(base)], ["videos"])
        tabs = channel_tab_urls(base, include_shorts=True, include_live=True)
        self.assertEqual([t for t, _ in tabs], ["videos", "shorts", "streams"])
        self.assertTrue(tabs[1][1].endswith("/@BroCodez/shorts"))


class FormatTests(unittest.TestCase):
    def test_selectors(self):
        self.assertEqual(build_format_selector("best"), "bv*+ba/b")
        self.assertEqual(build_format_selector("720p"), "bv*[height<=720]+ba/b[height<=720]")
        self.assertEqual(build_format_selector("1080p", audio_only=True), "bestaudio/best")
        with self.assertRaises(ValueError):
            build_format_selector("4k")

    def test_speed_limit(self):
        self.assertIsNone(parse_speed_limit(None))
        self.assertIsNone(parse_speed_limit("  "))
        self.assertEqual(parse_speed_limit("500K"), 500 * 1024)
        self.assertEqual(parse_speed_limit("2M"), 2 * 1024 * 1024)
        self.assertEqual(parse_speed_limit("1.5m"), int(1.5 * 1024 * 1024))
        for bad in ["fast", "2G", "-1M", "M"]:
            with self.assertRaises(ValueError):
                parse_speed_limit(bad)

    def test_label(self):
        self.assertEqual(format_label("1080p", False, "mp3", ["en"]), "1080p · MP4 · EN subs")
        self.assertEqual(format_label("best", False, "mp3", []), "Best quality · MP4")
        self.assertEqual(format_label("720p", True, "m4a", ["en"]), "Audio · M4A")


class UtilTests(unittest.TestCase):
    def test_formats(self):
        self.assertEqual(format_duration(65), "1:05")
        self.assertEqual(format_duration(3725), "1:02:05")
        self.assertEqual(format_duration(None), "--:--")
        self.assertEqual(format_size(512), "512 B")
        self.assertEqual(format_size(1536), "1.5 KiB")
        self.assertEqual(format_size(184.2 * 1024 * 1024), "184.2 MiB")
        self.assertEqual(format_size(None), "--")
        self.assertEqual(format_speed(1024 * 1024), "1.0 MiB/s")
        self.assertEqual(format_speed(None), "--")
        self.assertEqual(format_eta(75), "01:15")
        self.assertEqual(format_eta(3700), "1:01:40")
        self.assertEqual(format_eta(None), "--")

    def test_safe_name(self):
        self.assertEqual(safe_name('Bro Code: Java/OOP? "Part 1"'), "Bro Code JavaOOP Part 1")
        self.assertEqual(safe_name("   ...  "), "untitled")
        self.assertEqual(safe_name("../../etc/passwd"), "etcpasswd")
        self.assertLessEqual(len(safe_name("x" * 500)), 80)


if __name__ == "__main__":
    unittest.main()
