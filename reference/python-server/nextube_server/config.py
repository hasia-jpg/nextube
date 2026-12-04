"""Settings read from environment variables (see .env.example)."""
from __future__ import annotations

import os
from dataclasses import dataclass, field
from pathlib import Path


def _csv(value: str) -> list[str]:
    return [item.strip() for item in value.split(",") if item.strip()]


@dataclass(frozen=True)
class Settings:
    data_dir: Path = Path("./data")
    cors_origins: list[str] = field(
        default_factory=lambda: ["http://localhost:8443", "http://localhost:5173"]
    )
    max_concurrent_jobs: int = 2
    max_items_per_inspect: int = 500
    max_log_lines: int = 500

    @classmethod
    def from_env(cls) -> "Settings":
        return cls(
            data_dir=Path(os.getenv("NEXTUBE_DATA_DIR", "./data")),
            cors_origins=_csv(
                os.getenv("NEXTUBE_CORS_ORIGINS", "http://localhost:8443,http://localhost:5173")
            ),
            max_concurrent_jobs=int(os.getenv("NEXTUBE_MAX_CONCURRENT_JOBS", "2")),
            max_items_per_inspect=int(os.getenv("NEXTUBE_MAX_ITEMS_PER_INSPECT", "500")),
            max_log_lines=int(os.getenv("NEXTUBE_MAX_LOG_LINES", "500")),
        )
