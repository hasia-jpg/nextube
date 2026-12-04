"""Run a download job with yt-dlp, reporting progress through a worker context.

The context (`ctx`) must provide: log(message), progress(percent, speed, eta), should_stop().
"""
from __future__ import annotations

from pathlib import Path
from typing import Any

from .errors import JobInterrupted
from .inspector import read_archive_ids  # noqa: F401  (re-exported for callers)
from .urls import classify_url
from .util import format_eta, format_speed, safe_name
from .ydl_opts import build_ydl_opts, with_defaults


class _LogBridge:
    """Forward yt-dlp log lines to the job log and remember the last error."""

    def __init__(self, ctx) -> None:
        self.ctx = ctx
        self.last_error = ""

    def debug(self, msg: str) -> None:
        if not msg.startswith("[debug]"):
            self.ctx.log(msg)

    def info(self, msg: str) -> None:
        self.ctx.log(msg)

    def warning(self, msg: str) -> None:
        self.ctx.log(f"WARNING: {msg}")

    def error(self, msg: str) -> None:
        self.last_error = msg
        self.ctx.log(f"ERROR: {msg}")


def make_progress_hook(ctx, cancel_exc: type[BaseException]):
    def hook(d: dict) -> None:
        if ctx.should_stop():
            raise cancel_exc("Interrupted by user")
        status = d.get("status")
        if status == "downloading":
            total = d.get("total_bytes") or d.get("total_bytes_estimate")
            done = d.get("downloaded_bytes") or 0
            item_fraction = (done / total) if total else 0.0
            info = d.get("info_dict") or {}
            index = info.get("playlist_index") or 1
            count = info.get("n_entries") or info.get("playlist_count") or 1
            overall = ((index - 1) + min(item_fraction, 1.0)) / max(count, 1) * 100
            ctx.progress(min(overall, 99.9), format_speed(d.get("speed")), format_eta(d.get("eta")))
        elif status == "finished":
            ctx.log(f"[download] finished {Path(d.get('filename') or '').name}")

    return hook


def archive_path_for(data_dir: Path, source_id: str | None) -> Path:
    return Path(data_dir) / "archive" / f"{safe_name(source_id or 'misc', 'misc')}.txt"


def run_download(
    job,
    ctx,
    *,
    data_dir: Path,
    cookies_file: Path | None = None,
    ydl_cls=None,
    cancel_exc: type[BaseException] | None = None,
    date_range_cls=None,
) -> None:
    """Download everything a job asks for. Raises JobInterrupted if paused or cancelled."""
    info = classify_url(job.url)
    if info.kind == "unknown":
        raise ValueError("Unsupported link")
    options = with_defaults(job.options)

    if ydl_cls is None:
        import yt_dlp
        from yt_dlp.utils import DateRange, DownloadCancelled

        ydl_cls = yt_dlp.YoutubeDL
        cancel_exc = cancel_exc or DownloadCancelled
        date_range_cls = date_range_cls or DateRange
    cancel_exc = cancel_exc or JobInterrupted

    date_range = None
    if options["since_date"] and date_range_cls is not None:
        date_range = date_range_cls(start=str(options["since_date"]).replace("-", ""))

    bridge = _LogBridge(ctx)
    base_dir = Path(data_dir) / "library" / "local"
    opts: dict[str, Any] = build_ydl_opts(
        options,
        kind=info.kind,
        source_name=job.title or info.id or "Nextube",
        base_dir=base_dir,
        archive_file=archive_path_for(data_dir, info.id),
        progress_hook=make_progress_hook(ctx, cancel_exc),
        logger=bridge,
        date_range=date_range,
        cookies_file=cookies_file,
    )
    Path(base_dir).mkdir(parents=True, exist_ok=True)
    if "download_archive" in opts:
        Path(opts["download_archive"]).parent.mkdir(parents=True, exist_ok=True)

    passes = max(1, int(options["retry_passes"]))
    ctx.log(f"[nextube] Starting {info.kind} download: {job.title or info.url}")
    try:
        with ydl_cls(opts) as ydl:
            for attempt in range(1, passes + 1):
                if ctx.should_stop():
                    raise JobInterrupted()
                result = ydl.download([info.url])
                if not result:
                    return
                ctx.log(f"[retry] pass {attempt}/{passes} had errors; retrying the remaining items")
            raise RuntimeError(bridge.last_error or "Some items could not be downloaded")
    except cancel_exc as exc:
        if cancel_exc is JobInterrupted:
            raise
        raise JobInterrupted() from exc
