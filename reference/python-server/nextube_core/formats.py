"""Quality, audio and rate-limit helpers. Pure functions."""
from __future__ import annotations

import re

QUALITIES = ("best", "1080p", "720p", "480p", "360p")
AUDIO_FORMATS = ("mp3", "m4a")
_HEIGHTS = {"1080p": 1080, "720p": 720, "480p": 480, "360p": 360}


def build_format_selector(quality: str = "best", audio_only: bool = False) -> str:
    if audio_only:
        return "bestaudio/best"
    if quality == "best":
        return "bv*+ba/b"
    height = _HEIGHTS.get(quality)
    if height is None:
        raise ValueError(f"Unknown quality: {quality!r}")
    return f"bv*[height<={height}]+ba/b[height<={height}]"


_SPEED = re.compile(r"^\s*(\d+(?:\.\d+)?)\s*([KkMm]?)\s*$")


def parse_speed_limit(text: str | None) -> int | None:
    """'2M' -> 2097152 bytes/s, '500K' -> 512000, '' or None -> no limit."""
    if text is None or not str(text).strip():
        return None
    match = _SPEED.match(str(text))
    if not match:
        raise ValueError(f"Invalid speed limit: {text!r} (use e.g. 500K or 2M)")
    number, unit = float(match.group(1)), match.group(2).upper()
    factor = {"": 1, "K": 1024, "M": 1024 * 1024}[unit]
    value = int(number * factor)
    return value if value > 0 else None


def format_label(
    quality: str, audio_only: bool, audio_format: str, subtitle_langs: list[str]
) -> str:
    """Short text shown on job cards, e.g. '1080p · MP4 · EN subs' or 'Audio · MP3'."""
    if audio_only:
        return f"Audio · {audio_format.upper()}"
    parts = ["Best quality" if quality == "best" else quality, "MP4"]
    if subtitle_langs:
        parts.append(" ".join(lang.upper() for lang in subtitle_langs[:3]) + " subs")
    return " · ".join(parts)
