"""Turn raw downloader errors into a plain-language reason and a suggested fix."""
from __future__ import annotations

_RULES: list[tuple[tuple[str, ...], str, str]] = [
    (("confirm your age", "age-restricted", "age restricted"),
     "This video is age restricted.",
     "Upload a cookies.txt from a signed-in account in Settings, then retry."),
    (("not a bot", "http error 429", "too many requests"),
     "YouTube is limiting requests from our servers right now.",
     "Retry in a few minutes. A cookies.txt in Settings can also help."),
    (("private video", "this video is private"),
     "This video is private.", "Only the owner can access it. Try a different video."),
    (("members-only", "members only", "join this channel"),
     "This video is for channel members only.",
     "Upload a cookies.txt from a member account in Settings, then retry."),
    (("video unavailable", "has been removed", "no longer available", "does not exist"),
     "This video is unavailable.", "It may have been removed. Try a different video."),
    (("http error 403", "403: forbidden", "forbidden"),
     "HTTP 403 Forbidden: YouTube refused the request.",
     "Retry in a few minutes, or upload a cookies.txt in Settings for member-only streams."),
    (("ffmpeg", "ffprobe"),
     "Media processing is temporarily unavailable.",
     "Retry later. If it keeps failing, contact support."),
    (("unable to download webpage", "timed out", "connection reset", "network is unreachable"),
     "Network problem while reaching YouTube.", "Retry in a moment."),
]


def classify_error(message: str) -> tuple[str, str]:
    lowered = (message or "").lower()
    for needles, reason, fix in _RULES:
        if any(n in lowered for n in needles):
            return reason, fix
    return (
        "The job failed unexpectedly.",
        "Retry the job. If it keeps failing, check the log for details.",
    )


class JobInterrupted(Exception):
    """Raised inside a worker when the user paused or cancelled the job."""
