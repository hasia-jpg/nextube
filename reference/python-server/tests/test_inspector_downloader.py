import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace

from nextube_core.downloader import make_progress_hook, run_download
from nextube_core.errors import JobInterrupted
from nextube_core.inspector import InspectError, inspect_url, read_archive_ids

VID = "dQw4w9WgXcQ"
PL = "PLZPZq0r_RZOOkUQbat8LyQii36cJf2SWQ"


def fake_ydl(data):
    class FakeYDL:
        calls = []

        def __init__(self, opts):
            self.opts = opts

        def __enter__(self):
            return self

        def __exit__(self, *exc):
            return False

        def extract_info(self, url, download=False):
            FakeYDL.calls.append((url, self.opts))
            value = data[url]
            if isinstance(value, Exception):
                raise value
            return value

    return FakeYDL


class InspectTests(unittest.TestCase):
    def test_unknown_link(self):
        with self.assertRaises(InspectError):
            inspect_url("https://example.com/x", ydl_cls=fake_ydl({}))

    def test_single_video(self):
        url = f"https://www.youtube.com/watch?v={VID}"
        cls = fake_ydl({url: {"id": VID, "title": "Intro", "channel": "Bro Code", "duration": 125,
                              "upload_date": "20240131", "subtitles": {"en": []}}})
        result = inspect_url(url, ydl_cls=cls)
        self.assertEqual(result["kind"], "video")
        self.assertEqual(result["title"], "Intro")
        item = result["items"][0]
        self.assertEqual((item["duration"], item["publishedAt"], item["hasCaptions"]), ("2:05", "2024-01-31", True))

    def test_playlist_with_archive_and_truncation(self):
        url = f"https://www.youtube.com/playlist?list={PL}"
        entries = [{"id": f"vid{i:08d}", "title": f"Lesson {i}", "duration": 60 * i} for i in range(1, 6)]
        entries.insert(2, None)  # a private/removed entry
        cls = fake_ydl({url: {"title": "Java Course", "channel": "Bro Code", "entries": entries}})
        result = inspect_url(url, max_items=4, archived_ids={"vid00000002"}, ydl_cls=cls)
        self.assertEqual(result["kind"], "playlist")
        self.assertEqual(result["itemCount"], 4)
        self.assertTrue(result["truncated"])
        self.assertEqual([i["index"] for i in result["items"]], [1, 2, 3, 4])
        self.assertTrue(result["items"][1]["alreadyDownloaded"])
        self.assertFalse(result["items"][0]["alreadyDownloaded"])
        self.assertTrue(result["items"][0]["thumbnail"].startswith("https://i.ytimg.com/vi/"))
        _, opts = cls.calls[0]
        self.assertEqual(opts["extract_flat"], "in_playlist")

    def test_channel_tabs_merge_and_optional_tab_failure(self):
        base = "https://www.youtube.com/@BroCodez"
        cls = fake_ydl({
            base + "/videos": {"title": "Bro Code - Videos", "channel": "Bro Code",
                               "entries": [{"id": "aaaaaaaaaaa", "title": "A", "duration": 10}]},
            base + "/shorts": {"entries": [{"id": "bbbbbbbbbbb", "title": "B", "duration": 5},
                                           {"id": "aaaaaaaaaaa", "title": "A dup"}]},
            base + "/streams": RuntimeError("This channel does not have a streams tab"),
        })
        result = inspect_url(base, include_shorts=True, include_live=True, ydl_cls=cls)
        self.assertEqual(result["title"], "Bro Code")
        self.assertEqual([i["id"] for i in result["items"]], ["aaaaaaaaaaa", "bbbbbbbbbbb"])
        self.assertTrue(result["items"][1]["isShort"])

    def test_main_tab_failure_raises(self):
        base = "https://www.youtube.com/@Missing"
        cls = fake_ydl({base + "/videos": RuntimeError("404")})
        with self.assertRaises(InspectError):
            inspect_url(base, ydl_cls=cls)

    def test_empty_playlist(self):
        url = f"https://www.youtube.com/playlist?list={PL}"
        with self.assertRaises(InspectError):
            inspect_url(url, ydl_cls=fake_ydl({url: {"title": "Empty", "entries": []}}))

    def test_read_archive_ids(self):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / "a.txt"
            p.write_text("youtube abc12345678\nyoutube def12345678\n\njunk\n")
            self.assertEqual(read_archive_ids(p), {"abc12345678", "def12345678"})
            self.assertEqual(read_archive_ids(Path(d) / "missing.txt"), set())
            self.assertEqual(read_archive_ids(None), set())


class FakeCtx:
    def __init__(self, stop=False):
        self.logs, self.progress_calls, self.stop = [], [], stop

    def log(self, message):
        self.logs.append(message)

    def progress(self, pct, speed="--", eta="--"):
        self.progress_calls.append((pct, speed, eta))

    def should_stop(self):
        return self.stop


class DownloadTests(unittest.TestCase):
    def job(self, **options):
        return SimpleNamespace(url=f"https://www.youtube.com/playlist?list={PL}", title="Java Course",
                               options=options)

    def make_cls(self, results):
        results = list(results)

        class FakeYDL:
            instances = []

            def __init__(self, opts):
                self.opts = opts
                FakeYDL.instances.append(self)

            def __enter__(self):
                return self

            def __exit__(self, *exc):
                return False

            def download(self, urls):
                hook = self.opts["progress_hooks"][0]
                hook({"status": "downloading", "downloaded_bytes": 50, "total_bytes": 100,
                      "speed": 1048576, "eta": 5, "info_dict": {"playlist_index": 2, "n_entries": 4}})
                hook({"status": "finished", "filename": "/x/002 - Lesson [id].mp4"})
                code = results.pop(0)
                if code:
                    self.opts["logger"].error("HTTP Error 403: Forbidden")
                return code

        return FakeYDL

    def test_success_reports_progress(self):
        ctx, cls = FakeCtx(), self.make_cls([0])
        with tempfile.TemporaryDirectory() as d:
            run_download(self.job(), ctx, data_dir=Path(d), ydl_cls=cls)
            opts = cls.instances[0].opts
            self.assertIn("download_archive", opts)
            self.assertTrue((Path(d) / "archive").is_dir())
        pct, speed, eta = ctx.progress_calls[0]
        self.assertAlmostEqual(pct, 37.5)  # item 2 of 4, halfway: (1 + 0.5) / 4
        self.assertEqual((speed, eta), ("1.0 MiB/s", "00:05"))
        self.assertTrue(any("finished 002 - Lesson [id].mp4" in line for line in ctx.logs))

    def test_retry_passes_then_success(self):
        ctx, cls = FakeCtx(), self.make_cls([1, 1, 0])
        with tempfile.TemporaryDirectory() as d:
            run_download(self.job(retry_passes=3), ctx, data_dir=Path(d), ydl_cls=cls)
        self.assertEqual(sum("[retry] pass" in line for line in ctx.logs), 2)

    def test_all_passes_fail_raises_with_last_error(self):
        ctx, cls = FakeCtx(), self.make_cls([1, 1])
        with tempfile.TemporaryDirectory() as d:
            with self.assertRaises(RuntimeError) as cm:
                run_download(self.job(retry_passes=2), ctx, data_dir=Path(d), ydl_cls=cls)
        self.assertIn("403", str(cm.exception))

    def test_stop_raises_job_interrupted(self):
        ctx, cls = FakeCtx(stop=True), self.make_cls([0])
        with tempfile.TemporaryDirectory() as d:
            with self.assertRaises(JobInterrupted):
                run_download(self.job(), ctx, data_dir=Path(d), ydl_cls=cls)

    def test_hook_uses_given_cancel_exception(self):
        class Cancel(Exception):
            pass

        hook = make_progress_hook(FakeCtx(stop=True), Cancel)
        with self.assertRaises(Cancel):
            hook({"status": "downloading"})

    def test_unknown_link_rejected(self):
        job = SimpleNamespace(url="https://example.com", title="x", options={})
        with self.assertRaises(ValueError):
            run_download(job, FakeCtx(), data_dir=Path("."), ydl_cls=self.make_cls([0]))


if __name__ == "__main__":
    unittest.main()
