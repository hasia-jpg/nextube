"""Classify and normalise YouTube links. Pure functions, no network."""
from __future__ import annotations

import re
from dataclasses import dataclass
from urllib.parse import parse_qs, urlparse

YOUTUBE_HOSTS = {
    "youtube.com",
    "www.youtube.com",
    "m.youtube.com",
    "music.youtube.com",
    "youtu.be",
    "www.youtu.be",
}
_VIDEO_ID = re.compile(r"^[A-Za-z0-9_-]{11}$")
_PLAYLIST_ID = re.compile(r"^[A-Za-z0-9_-]{10,64}$")
_CHANNEL_ID = re.compile(r"^UC[A-Za-z0-9_-]{22}$")
_CHANNEL_TABS = {"videos", "shorts", "streams", "live", "playlists", "featured", "about"}


@dataclass(frozen=True)
class UrlInfo:
    kind: str  # "video" | "playlist" | "channel" | "unknown"
    id: str | None
    url: str  # normalised URL, or the cleaned input when unknown


def _video(video_id: str) -> UrlInfo:
    return UrlInfo("video", video_id, f"https://www.youtube.com/watch?v={video_id}")


def _playlist(list_id: str) -> UrlInfo:
    return UrlInfo("playlist", list_id, f"https://www.youtube.com/playlist?list={list_id}")


def classify_url(raw: str) -> UrlInfo:
    text = (raw or "").strip()
    if not text:
        return UrlInfo("unknown", None, "")
    if _VIDEO_ID.match(text):
        return _video(text)
    if "://" not in text:
        text = "https://" + text
    try:
        parsed = urlparse(text)
    except ValueError:
        return UrlInfo("unknown", None, text)
    host = (parsed.hostname or "").lower()
    if parsed.scheme not in ("http", "https") or host not in YOUTUBE_HOSTS:
        return UrlInfo("unknown", None, text)

    query = parse_qs(parsed.query)
    parts = [p for p in parsed.path.split("/") if p]
    list_id = (query.get("list") or [""])[0]
    # Auto-generated "mix" lists (RD...) are endless; treat the link as a single video.
    usable_list = bool(list_id) and not list_id.startswith("RD") and bool(_PLAYLIST_ID.match(list_id))

    if host.endswith("youtu.be"):
        if parts and _VIDEO_ID.match(parts[0]):
            return _playlist(list_id) if usable_list else _video(parts[0])
        return UrlInfo("unknown", None, text)

    if not parts:
        return UrlInfo("unknown", None, text)

    head = parts[0]
    if head == "watch":
        video_id = (query.get("v") or [""])[0]
        if usable_list:
            return _playlist(list_id)
        if _VIDEO_ID.match(video_id):
            return _video(video_id)
        return UrlInfo("unknown", None, text)
    if head == "playlist":
        return _playlist(list_id) if usable_list else UrlInfo("unknown", None, text)
    if head in ("shorts", "live", "embed", "v") and len(parts) > 1 and _VIDEO_ID.match(parts[1]):
        return _video(parts[1])
    if head.startswith("@") and len(head) > 1:
        return UrlInfo("channel", head, f"https://www.youtube.com/{head}")
    if head == "channel" and len(parts) > 1 and _CHANNEL_ID.match(parts[1]):
        return UrlInfo("channel", parts[1], f"https://www.youtube.com/channel/{parts[1]}")
    if head in ("c", "user") and len(parts) > 1:
        return UrlInfo("channel", parts[1], f"https://www.youtube.com/{head}/{parts[1]}")
    return UrlInfo("unknown", None, text)


def strip_channel_tab(url: str) -> str:
    """Remove a trailing /videos, /shorts, ... tab from a channel URL."""
    parts = url.rstrip("/").split("/")
    if parts and parts[-1] in _CHANNEL_TABS:
        parts = parts[:-1]
    return "/".join(parts)


def channel_tab_urls(
    channel_url: str, *, include_shorts: bool = False, include_live: bool = False
) -> list[tuple[str, str]]:
    """Return (tab_name, url) pairs to extract for a channel. Videos are always included."""
    base = strip_channel_tab(channel_url)
    tabs = [("videos", f"{base}/videos")]
    if include_shorts:
        tabs.append(("shorts", f"{base}/shorts"))
    if include_live:
        tabs.append(("streams", f"{base}/streams"))
    return tabs
