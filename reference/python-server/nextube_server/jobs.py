"""In-memory job manager: queue, state machine, pause/resume/cancel/retry, live events.

Jobs run in worker threads (yt-dlp is blocking). All job state changes are applied on the
event-loop thread, so there are no locks. State is lost on restart; a database comes later.
"""
from __future__ import annotations

import asyncio
import time
import uuid
from dataclasses import dataclass, field
from datetime import datetime, timezone
from typing import Any, Callable

from nextube_core.errors import JobInterrupted, classify_error

TERMINAL_STATES = {"completed", "failed", "cancelled"}


class JobNotFound(KeyError):
    pass


class InvalidTransition(Exception):
    pass


def _now() -> str:
    return datetime.now(timezone.utc).isoformat(timespec="seconds")


@dataclass
class Job:
    id: str
    type: str
    source_url: str
    title: str
    source_type: str
    options: dict[str, Any]
    format_label: str
    thumbnail: str = ""
    state: str = "queued"
    progress: float = 0.0
    speed: str = "--"
    eta: str = "--"
    logs: list[str] = field(default_factory=list)
    failure_reason: str | None = None
    failure_fix: str | None = None
    created_at: str = field(default_factory=_now)
    finished_at: str | None = None
    attempts: int = 0
    # internal
    stop_requested: str | None = None  # "pause" | "cancel"
    run_id: int = 0

    @property
    def url(self) -> str:
        return self.source_url


class EventBus:
    """Fan-out of job events to SSE subscribers. Call publish() on the event-loop thread."""

    def __init__(self) -> None:
        self._subs: dict[str, set[asyncio.Queue]] = {}

    def subscribe(self, job_id: str) -> asyncio.Queue:
        queue: asyncio.Queue = asyncio.Queue(maxsize=1000)
        self._subs.setdefault(job_id, set()).add(queue)
        return queue

    def unsubscribe(self, job_id: str, queue: asyncio.Queue) -> None:
        subs = self._subs.get(job_id)
        if subs:
            subs.discard(queue)
            if not subs:
                self._subs.pop(job_id, None)

    def publish(self, job_id: str, event: dict[str, Any]) -> None:
        for queue in list(self._subs.get(job_id, ())):
            if queue.full():
                try:
                    queue.get_nowait()  # drop the oldest event rather than block
                except asyncio.QueueEmpty:
                    pass
            queue.put_nowait(event)


class WorkerContext:
    """What a runner sees. Safe to call from the worker thread."""

    def __init__(self, manager: "JobManager", job: Job, min_interval: float = 0.5) -> None:
        self._manager = manager
        self._job = job
        self._min_interval = min_interval
        self._last_progress = 0.0

    def log(self, message: str) -> None:
        self._manager._call(self._manager._apply_log, self._job, str(message))

    def progress(self, percent: float, speed: str = "--", eta: str = "--") -> None:
        now = time.monotonic()
        if percent < 100 and now - self._last_progress < self._min_interval:
            return
        self._last_progress = now
        self._manager._call(self._manager._apply_progress, self._job, float(percent), speed, eta)

    def should_stop(self) -> bool:
        return self._job.stop_requested is not None


Runner = Callable[[Job, WorkerContext], None]


class JobManager:
    def __init__(self, runner: Runner, max_concurrent: int = 2, max_log_lines: int = 500) -> None:
        self._runner = runner
        self._semaphore = asyncio.Semaphore(max_concurrent)
        self._max_log_lines = max_log_lines
        self._jobs: dict[str, Job] = {}
        self._tasks: set[asyncio.Task] = set()
        self._loop: asyncio.AbstractEventLoop | None = None
        self.bus = EventBus()

    # ---- public API -------------------------------------------------------------------
    def create(
        self,
        *,
        type: str,
        source_url: str,
        title: str,
        source_type: str,
        options: dict[str, Any],
        format_label: str,
        thumbnail: str = "",
    ) -> Job:
        self._loop = asyncio.get_running_loop()
        job = Job(
            id=uuid.uuid4().hex[:12],
            type=type,
            source_url=source_url,
            title=title,
            source_type=source_type,
            options=options,
            format_label=format_label,
            thumbnail=thumbnail,
        )
        self._jobs[job.id] = job
        self._schedule(job)
        return job

    def get(self, job_id: str) -> Job:
        try:
            return self._jobs[job_id]
        except KeyError:
            raise JobNotFound(job_id) from None

    def list(self) -> list[Job]:
        return sorted(self._jobs.values(), key=lambda j: j.created_at, reverse=True)

    def pause(self, job_id: str) -> Job:
        job = self.get(job_id)
        if job.state == "running":
            if job.stop_requested is None:
                job.stop_requested = "pause"
                self._apply_log(job, "[nextube] Pause requested")
        elif job.state == "queued":
            job.run_id += 1  # invalidates the pending scheduled run
            self._set_state(job, "paused")
        else:
            raise InvalidTransition(f"Cannot pause a {job.state} job")
        return job

    def resume(self, job_id: str) -> Job:
        job = self.get(job_id)
        if job.state != "paused":
            raise InvalidTransition(f"Cannot resume a {job.state} job")
        self._set_state(job, "queued")
        self._schedule(job)
        return job

    def cancel(self, job_id: str) -> Job:
        job = self.get(job_id)
        if job.state == "running":
            if job.stop_requested is None:
                job.stop_requested = "cancel"
                self._apply_log(job, "[nextube] Cancel requested")
        elif job.state in ("queued", "paused"):
            job.run_id += 1
            job.finished_at = _now()
            self._set_state(job, "cancelled")
        else:
            raise InvalidTransition(f"Cannot cancel a {job.state} job")
        return job

    def retry(self, job_id: str) -> Job:
        job = self.get(job_id)
        if job.state not in ("failed", "cancelled"):
            raise InvalidTransition(f"Cannot retry a {job.state} job")
        job.failure_reason = job.failure_fix = None
        job.finished_at = None
        job.progress = 0.0
        job.speed = job.eta = "--"
        self._apply_log(job, "[nextube] Retrying (finished items are skipped)")
        self._set_state(job, "queued")
        self._schedule(job)
        return job

    async def wait_idle(self) -> None:
        """Wait until all scheduled runs finish (used by tests)."""
        while self._tasks:
            await asyncio.gather(*list(self._tasks), return_exceptions=True)

    # ---- internals --------------------------------------------------------------------
    def _schedule(self, job: Job) -> None:
        job.run_id += 1
        task = asyncio.create_task(self._run(job, job.run_id))
        self._tasks.add(task)
        task.add_done_callback(self._tasks.discard)

    def _call(self, fn: Callable[..., None], *args: Any) -> None:
        """Run fn on the event-loop thread (works from worker threads too)."""
        assert self._loop is not None
        self._loop.call_soon_threadsafe(fn, *args)

    def _emit(self, job: Job, event: dict[str, Any]) -> None:
        event["jobId"] = job.id
        self.bus.publish(job.id, event)

    def _set_state(self, job: Job, state: str) -> None:
        job.state = state
        self._emit(job, {"type": "state", "state": state, "progress": job.progress})

    def _apply_log(self, job: Job, line: str) -> None:
        job.logs.append(line)
        if len(job.logs) > self._max_log_lines:
            del job.logs[: len(job.logs) - self._max_log_lines]
        self._emit(job, {"type": "log", "line": line})

    def _apply_progress(self, job: Job, percent: float, speed: str, eta: str) -> None:
        job.progress = max(0.0, min(100.0, percent))
        job.speed, job.eta = speed, eta
        self._emit(job, {"type": "progress", "progress": job.progress, "speed": speed, "eta": eta})

    async def _run(self, job: Job, run_id: int) -> None:
        async with self._semaphore:
            if job.state != "queued" or job.run_id != run_id:
                return  # paused, cancelled or superseded while waiting
            job.stop_requested = None
            job.attempts += 1
            self._set_state(job, "running")
            ctx = WorkerContext(self, job)
            try:
                await asyncio.to_thread(self._runner, job, ctx)
            except JobInterrupted:
                if job.stop_requested == "pause":
                    job.stop_requested = None
                    self._set_state(job, "paused")
                else:
                    job.stop_requested = None
                    job.finished_at = _now()
                    self._set_state(job, "cancelled")
            except Exception as exc:  # noqa: BLE001
                reason, fix = classify_error(str(exc))
                job.failure_reason, job.failure_fix = reason, fix
                self._apply_log(job, f"[error] {exc}")
                job.stop_requested = None
                job.finished_at = _now()
                self._set_state(job, "failed")
            else:
                job.stop_requested = None
                job.progress, job.speed, job.eta = 100.0, "--", "--"
                job.finished_at = _now()
                self._apply_log(job, "[done] Finished")
                self._set_state(job, "completed")
