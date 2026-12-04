"""FastAPI application factory and routes."""
from __future__ import annotations

import asyncio
import json
import shutil
from functools import partial
from typing import Any, Callable

from fastapi import FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse, StreamingResponse

from nextube_core.downloader import archive_path_for, run_download
from nextube_core.errors import classify_error
from nextube_core.formats import format_label
from nextube_core.inspector import InspectError, inspect_url, read_archive_ids
from nextube_core.urls import classify_url
from nextube_core.util import thumbnail_for

from .config import Settings
from .jobs import TERMINAL_STATES, InvalidTransition, JobManager, JobNotFound
from .schemas import InspectRequest, InspectResponse, JobCreate, JobOut

SOURCE_TYPES = {"video": "Video", "playlist": "Playlist", "channel": "Channel"}


def _job_json(job) -> dict[str, Any]:
    return JobOut.model_validate(job).model_dump(by_alias=True, mode="json")


def _sse(event: str, data: dict[str, Any]) -> str:
    return f"event: {event}\ndata: {json.dumps(data)}\n\n"


def _ytdlp_version() -> str | None:
    try:
        from yt_dlp.version import __version__

        return __version__
    except Exception:  # noqa: BLE001
        return None


def create_app(
    settings: Settings | None = None,
    *,
    manager: JobManager | None = None,
    inspector: Callable[..., dict] | None = None,
    runner: Callable[..., None] | None = None,
) -> FastAPI:
    """Build the app. `manager`, `inspector` and `runner` can be replaced in tests."""
    settings = settings or Settings.from_env()
    app = FastAPI(title="Nextube API", version="0.1.0")
    app.add_middleware(
        CORSMiddleware,
        allow_origins=settings.cors_origins,
        allow_methods=["*"],
        allow_headers=["*"],
    )

    if runner is None:
        runner = lambda job, ctx: run_download(job, ctx, data_dir=settings.data_dir)  # noqa: E731
    manager = manager or JobManager(
        runner, max_concurrent=settings.max_concurrent_jobs, max_log_lines=settings.max_log_lines
    )
    inspector = inspector or inspect_url
    app.state.manager = manager

    @app.exception_handler(JobNotFound)
    async def _not_found(_, exc: JobNotFound):
        return JSONResponse(status_code=404, content={"detail": "Job not found"})

    @app.exception_handler(InvalidTransition)
    async def _conflict(_, exc: InvalidTransition):
        return JSONResponse(status_code=409, content={"detail": str(exc)})

    @app.get("/api/health")
    async def health() -> dict[str, str]:
        return {"status": "ok"}

    @app.get("/api/system/status")
    async def system_status() -> dict[str, Any]:
        version = _ytdlp_version()
        return {
            "ytDlp": {"installed": version is not None, "version": version},
            "ffmpeg": {"installed": shutil.which("ffmpeg") is not None},
        }

    @app.post("/api/inspect", response_model=InspectResponse, response_model_by_alias=True)
    async def inspect(req: InspectRequest):
        info = classify_url(req.url)
        if info.kind == "unknown":
            raise HTTPException(422, "That doesn't look like a YouTube video, playlist or channel link.")
        archived = read_archive_ids(archive_path_for(settings.data_dir, info.id))
        try:
            result = await asyncio.to_thread(
                partial(
                    inspector,
                    req.url,
                    max_items=settings.max_items_per_inspect,
                    include_shorts=req.include_shorts,
                    include_live=req.include_live,
                    archived_ids=archived,
                )
            )
        except InspectError as exc:
            raise HTTPException(422, str(exc)) from exc
        except Exception as exc:  # noqa: BLE001
            reason, fix = classify_error(str(exc))
            raise HTTPException(502, {"reason": reason, "fix": fix}) from exc
        return result

    @app.post("/api/jobs", status_code=201)
    async def create_job(req: JobCreate):
        info = classify_url(req.url)
        if info.kind == "unknown":
            raise HTTPException(422, "That doesn't look like a YouTube video, playlist or channel link.")
        options = req.options.model_dump()
        job = manager.create(
            type=req.type,
            source_url=info.url,
            title=req.title or info.url,
            source_type=SOURCE_TYPES[info.kind],
            options=options,
            format_label=format_label(
                options["quality"], options["audio_only"], options["audio_format"], options["subtitle_langs"]
            ),
            thumbnail=req.thumbnail or (thumbnail_for(info.id) if info.kind == "video" and info.id else ""),
        )
        return _job_json(job)

    @app.get("/api/jobs")
    async def list_jobs():
        return [_job_json(job) for job in manager.list()]

    @app.get("/api/jobs/{job_id}")
    async def get_job(job_id: str):
        return _job_json(manager.get(job_id))

    @app.post("/api/jobs/{job_id}/pause")
    async def pause_job(job_id: str):
        return _job_json(manager.pause(job_id))

    @app.post("/api/jobs/{job_id}/resume")
    async def resume_job(job_id: str):
        return _job_json(manager.resume(job_id))

    @app.post("/api/jobs/{job_id}/cancel")
    async def cancel_job(job_id: str):
        return _job_json(manager.cancel(job_id))

    @app.post("/api/jobs/{job_id}/retry")
    async def retry_job(job_id: str):
        return _job_json(manager.retry(job_id))

    @app.get("/api/jobs/{job_id}/events")
    async def job_events(job_id: str):
        job = manager.get(job_id)
        queue = manager.bus.subscribe(job_id)  # subscribe first so no event is missed

        async def stream():
            try:
                yield _sse("snapshot", _job_json(job))
                if job.state in TERMINAL_STATES:
                    return
                while True:
                    try:
                        event = await asyncio.wait_for(queue.get(), timeout=15)
                    except asyncio.TimeoutError:
                        yield ": ping\n\n"
                        continue
                    yield _sse(event["type"], event)
                    if event["type"] == "state" and event["state"] in TERMINAL_STATES:
                        return
            finally:
                manager.bus.unsubscribe(job_id, queue)

        return StreamingResponse(
            stream(),
            media_type="text/event-stream",
            headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"},
        )

    return app
