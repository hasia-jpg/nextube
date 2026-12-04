"""Resolve a YouTube link into a preview (title, channel, items) without downloading."""
from __future__ import annotations

from pathlib import Path
from typing import Any, Iterable

from .urls import UrlInfo, channel_tab_urls, classify_url
from .util import format_duration, thumbnail_for


class InspectError(Exception):
    pass


def read_archive_ids(path: Path | None) -> set[str]:
    """Video IDs from a yt-dlp download archive file (lines like 'youtube dQw4w9WgXcQ')."""
    if path is None or not Path(path).exists():
        return set()
    ids: set[str] = set()
    for line in Path(path).read_text(encoding="utf-8", errors="ignore").splitlines():
        parts = line.split()
        if len(parts) == 2:
            ids.add(parts[1])
    return ids


def _date(value: str | None) -> str:
    if value and len(value) == 8 and value.isdigit():
        return f"{value[:4]}-{value[4:6]}-{value[6:]}"
    return ""


def _item(entry: dict, index: int, tab: str, archived: Iterable[str]) -> dict[str, Any]:
    video_id = str(entry.get("id"))
    live = entry.get("live_status") in ("is_live", "is_upcoming") or tab == "streams"
    return {
        "id": video_id,
        "index": index,
        "title": entry.get("title") or "Untitled",
        "duration": "LIVE" if entry.get("live_status") == "is_live" else format_duration(entry.get("duration")),
        "publishedAt": _date(entry.get("upload_date")),
        "sizeEstimate": "",
        "hasCaptions": None,  # unknown without a full per-video lookup
        "isShort": tab == "shorts",
        "isLive": bool(live),
        "alreadyDownloaded": video_id in archived,
        "thumbnail": thumbnail_for(video_id),
    }


def _default_ydl_cls():
    import yt_dlp  # imported lazily so the rest of the package works without it

    return yt_dlp.YoutubeDL


def _extract(ydl_cls, url: str, opts: dict[str, Any]) -> dict | None:
    base = {"quiet": True, "no_warnings": True, "skip_download": True}
    base.update(opts)
    with ydl_cls(base) as ydl:
        return ydl.extract_info(url, download=False)


def inspect_url(
    url: str,
    *,
    max_items: int = 500,
    include_shorts: bool = False,
    include_live: bool = False,
    archived_ids: Iterable[str] = (),
    ydl_cls=None,
) -> dict[str, Any]:
    info: UrlInfo = classify_url(url)
    if info.kind == "unknown":
        raise InspectError("That doesn't look like a YouTube video, playlist or channel link.")
    ydl_cls = ydl_cls or _default_ydl_cls()
    archived = set(archived_ids)

    if info.kind == "video":
        data = _extract(ydl_cls, info.url, {"noplaylist": True})
        if not data:
            raise InspectError("Could not read this video.")
        video_id = str(data.get("id") or info.id)
        has_captions = bool(data.get("subtitles") or data.get("automatic_captions"))
        item = _item(data, 1, "videos", archived)
        item["id"] = video_id
        item["hasCaptions"] = has_captions
        item["publishedAt"] = _date(data.get("upload_date"))
        return {
            "kind": "video",
            "url": info.url,
            "title": data.get("title") or "Untitled",
            "channel": data.get("channel") or data.get("uploader") or "",
            "thumbnail": thumbnail_for(video_id),
            "itemCount": 1,
            "truncated": False,
            "items": [item],
        }

    flat = {"extract_flat": "in_playlist", "playlistend": max_items + 1}
    seen: set[str] = set()
    items: list[dict[str, Any]] = []
    title = channel = ""
    truncated = False

    if info.kind == "playlist":
        tabs = [("videos", info.url)]
    else:
        tabs = channel_tab_urls(info.url, include_shorts=include_shorts, include_live=include_live)

    for position, (tab, tab_url) in enumerate(tabs):
        try:
            data = _extract(ydl_cls, tab_url, flat)
        except Exception as exc:  # noqa: BLE001
            if position == 0:
                raise InspectError(str(exc)) from exc
            continue  # optional tabs (shorts/live) may simply not exist
        if not data:
            if position == 0:
                raise InspectError("Could not read this link.")
            continue
        if position == 0:
            channel = data.get("channel") or data.get("uploader") or ""
            raw_title = data.get("title") or channel or "Untitled"
            title = raw_title[: -len(" - Videos")] if raw_title.endswith(" - Videos") else raw_title
        for entry in data.get("entries") or []:
            if not entry or not entry.get("id"):
                continue
            entry_id = str(entry["id"])
            if entry_id in seen:
                continue
            if len(items) >= max_items:
                truncated = True
                break
            seen.add(entry_id)
            items.append(_item(entry, len(items) + 1, tab, archived))

    if not items:
        raise InspectError("No videos were found at that link.")
    return {
        "kind": info.kind,
        "url": info.url,
        "title": title,
        "channel": channel,
        "thumbnail": items[0]["thumbnail"],
        "itemCount": len(items),
        "truncated": truncated,
        "items": items,
    }
