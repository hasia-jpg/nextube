"""Formatting helpers for durations, sizes, speeds and file names."""
from __future__ import annotations

import re


def format_duration(seconds: float | int | None) -> str:
    if seconds is None:
        return "--:--"
    total = int(seconds)
    hours, rest = divmod(total, 3600)
    minutes, secs = divmod(rest, 60)
    return f"{hours}:{minutes:02d}:{secs:02d}" if hours else f"{minutes}:{secs:02d}"


def format_size(num_bytes: float | int | None) -> str:
    if not num_bytes:
        return "--"
    value = float(num_bytes)
    for unit in ("B", "KiB", "MiB", "GiB"):
        if value < 1024 or unit == "GiB":
            return f"{value:.0f} {unit}" if unit == "B" else f"{value:.1f} {unit}"
        value /= 1024
    return "--"


def format_speed(bytes_per_sec: float | int | None) -> str:
    return f"{format_size(bytes_per_sec)}/s" if bytes_per_sec else "--"


def format_eta(seconds: float | int | None) -> str:
    if seconds is None:
        return "--"
    total = int(seconds)
    hours, rest = divmod(total, 3600)
    minutes, secs = divmod(rest, 60)
    return f"{hours}:{minutes:02d}:{secs:02d}" if hours else f"{minutes:02d}:{secs:02d}"


_UNSAFE = re.compile(r'[\\/:*?"<>|\x00-\x1f]')


def safe_name(text: str, fallback: str = "untitled", max_len: int = 80) -> str:
    cleaned = _UNSAFE.sub("", text or "").strip(" .")
    cleaned = re.sub(r"\s+", " ", cleaned)[:max_len].rstrip(" .")
    return cleaned or fallback


def thumbnail_for(video_id: str) -> str:
    return f"https://i.ytimg.com/vi/{video_id}/mqdefault.jpg"
