"""Request and response models. JSON uses camelCase to match the frontend types."""
from __future__ import annotations

from typing import Literal, Optional

from pydantic import BaseModel, ConfigDict, Field, field_validator
from pydantic.alias_generators import to_camel

from nextube_core.formats import parse_speed_limit


class CamelModel(BaseModel):
    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True, from_attributes=True)


class DownloadOptions(CamelModel):
    quality: Literal["best", "1080p", "720p", "480p", "360p"] = "best"
    audio_only: bool = False
    audio_format: Literal["mp3", "m4a"] = "mp3"
    subtitle_langs: list[str] = Field(default_factory=list, max_length=10)
    include_auto_subs: bool = True
    embed_chapters: bool = False
    embed_tags: bool = False
    speed_limit: Optional[str] = None
    retry_passes: int = Field(default=3, ge=1, le=10)
    skip_downloaded: bool = True
    selected_ids: Optional[list[str]] = Field(default=None, max_length=2000)
    range_start: Optional[int] = Field(default=None, ge=1)
    range_end: Optional[int] = Field(default=None, ge=1)
    since_date: Optional[str] = Field(default=None, pattern=r"^\d{4}-\d{2}-\d{2}$")
    include_shorts: bool = False
    include_live: bool = False

    @field_validator("subtitle_langs")
    @classmethod
    def _langs(cls, value: list[str]) -> list[str]:
        for lang in value:
            if not (2 <= len(lang) <= 8) or not lang.replace("-", "").replace("_", "").isalnum():
                raise ValueError(f"Invalid language code: {lang!r}")
        return value

    @field_validator("speed_limit")
    @classmethod
    def _speed(cls, value: Optional[str]) -> Optional[str]:
        parse_speed_limit(value)  # raises ValueError if invalid
        return value or None

    @field_validator("range_end")
    @classmethod
    def _range(cls, value: Optional[int], info) -> Optional[int]:
        start = info.data.get("range_start")
        if value is not None and start is not None and value < start:
            raise ValueError("rangeEnd must be greater than or equal to rangeStart")
        return value


class JobCreate(CamelModel):
    type: Literal["download"] = "download"
    url: str = Field(min_length=1, max_length=500)
    title: Optional[str] = Field(default=None, max_length=200)
    thumbnail: Optional[str] = Field(default=None, max_length=500)
    options: DownloadOptions = Field(default_factory=DownloadOptions)


class JobOut(CamelModel):
    id: str
    title: str
    source_type: str
    source_url: str
    format_label: str
    progress: float
    speed: str
    eta: str
    state: Literal["queued", "running", "paused", "completed", "failed", "cancelled"]
    logs: list[str]
    failure_reason: Optional[str] = None
    failure_fix: Optional[str] = None
    created_at: str
    finished_at: Optional[str] = None
    thumbnail: str = ""


class InspectRequest(CamelModel):
    url: str = Field(min_length=1, max_length=500)
    include_shorts: bool = False
    include_live: bool = False


class VideoItem(CamelModel):
    id: str
    index: int
    title: str
    duration: str
    published_at: str = ""
    size_estimate: str = ""
    has_captions: Optional[bool] = None
    is_short: bool = False
    is_live: bool = False
    already_downloaded: bool = False
    thumbnail: str = ""


class InspectResponse(CamelModel):
    kind: Literal["video", "playlist", "channel"]
    url: str
    title: str
    channel: str = ""
    thumbnail: str = ""
    item_count: int
    truncated: bool = False
    items: list[VideoItem]
