"""Build the option dict for yt-dlp from a job's options. Pure: no yt-dlp import needed."""
from __future__ import annotations

from pathlib import Path
from typing import Any, Callable

from .formats import build_format_selector, parse_speed_limit
from .util import safe_name

DEFAULT_OPTIONS: dict[str, Any] = {
    "quality": "best",
    "audio_only": False,
    "audio_format": "mp3",
    "subtitle_langs": [],
    "include_auto_subs": True,
    "embed_chapters": False,
    "embed_tags": False,
    "speed_limit": None,
    "retry_passes": 3,
    "skip_downloaded": True,
    "selected_ids": None,
    "range_start": None,
    "range_end": None,
    "since_date": None,
    "include_shorts": False,
    "include_live": False,
}


def with_defaults(options: dict[str, Any] | None) -> dict[str, Any]:
    merged = dict(DEFAULT_OPTIONS)
    merged.update({k: v for k, v in (options or {}).items() if k in DEFAULT_OPTIONS})
    return merged


def output_template(base_dir: Path, source_name: str, kind: str, audio_only: bool) -> str:
    folder = Path(base_dir) / safe_name(source_name, "Nextube")
    if audio_only:
        folder = folder / "(audio)"
    name = (
        "%(title)s [%(id)s].%(ext)s"
        if kind == "video"
        else "%(playlist_index)03d - %(title)s [%(id)s].%(ext)s"
    )
    # A literal % in the folder path must be doubled for yt-dlp templates.
    return str(folder).replace("%", "%%") + "/" + name


def build_ydl_opts(
    options: dict[str, Any] | None,
    *,
    kind: str,
    source_name: str,
    base_dir: Path,
    archive_file: Path | None = None,
    progress_hook: Callable[[dict], None] | None = None,
    logger: Any = None,
    match_filter: Callable[..., str | None] | None = None,
    date_range: Any = None,
    cookies_file: Path | None = None,
    proxy: str | None = None,
) -> dict[str, Any]:
    o = with_defaults(options)
    audio_only = bool(o["audio_only"])
    opts: dict[str, Any] = {
        "format": build_format_selector(o["quality"], audio_only),
        "outtmpl": output_template(base_dir, source_name, kind, audio_only),
        "noplaylist": kind == "video",
        "continuedl": True,
        "retries": 10,
        "fragment_retries": 10,
        "concurrent_fragment_downloads": 2,
        "ignoreerrors": "only_download",
        "quiet": True,
        "noprogress": True,
        "restrictfilenames": False,
        "windowsfilenames": True,
    }
    postprocessors: list[dict[str, Any]] = []

    if audio_only:
        postprocessors.append(
            {"key": "FFmpegExtractAudio", "preferredcodec": o["audio_format"], "preferredquality": "192"}
        )
    else:
        opts["merge_output_format"] = "mp4"
        langs = list(o["subtitle_langs"] or [])
        if langs:
            opts["writesubtitles"] = True
            opts["writeautomaticsub"] = bool(o["include_auto_subs"])
            opts["subtitleslangs"] = langs
            postprocessors.append(
                {"key": "FFmpegSubtitlesConvertor", "format": "srt", "when": "before_dl"}
            )

    if o["embed_chapters"] or o["embed_tags"]:
        postprocessors.append(
            {
                "key": "FFmpegMetadata",
                "add_chapters": bool(o["embed_chapters"]),
                "add_metadata": bool(o["embed_tags"]),
            }
        )
    if o["embed_tags"]:
        opts["writethumbnail"] = True
        postprocessors.append({"key": "EmbedThumbnail"})
    if postprocessors:
        opts["postprocessors"] = postprocessors

    limit = parse_speed_limit(o["speed_limit"])
    if limit:
        opts["ratelimit"] = limit

    if kind != "video" and (o["range_start"] or o["range_end"]):
        start = o["range_start"] or 1
        end = o["range_end"] or ""
        opts["playlist_items"] = f"{start}-{end}"

    selected = o["selected_ids"]
    if selected and match_filter is None:
        wanted = set(selected)

        def match_filter(info: dict, *, incomplete: bool = False) -> str | None:  # noqa: F811
            return None if info.get("id") in wanted else "Not selected"

    if match_filter is not None:
        opts["match_filter"] = match_filter
    if date_range is not None:
        opts["daterange"] = date_range
    if o["skip_downloaded"] and archive_file is not None:
        opts["download_archive"] = str(archive_file)
    if progress_hook is not None:
        opts["progress_hooks"] = [progress_hook]
    if logger is not None:
        opts["logger"] = logger
    if cookies_file is not None:
        opts["cookiefile"] = str(cookies_file)
    if proxy:
        opts["proxy"] = proxy
    return opts
