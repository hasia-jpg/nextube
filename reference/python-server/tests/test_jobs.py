import asyncio
import threading
import time
import unittest

from nextube_core.errors import JobInterrupted
from nextube_server.jobs import InvalidTransition, JobManager, JobNotFound

NEW = dict(type="download", source_url="https://www.youtube.com/watch?v=dQw4w9WgXcQ", title="T",
           source_type="Video", options={}, format_label="Best quality · MP4")


def drain(queue):
    events = []
    while not queue.empty():
        events.append(queue.get_nowait())
    return events


class JobTests(unittest.IsolatedAsyncioTestCase):
    async def test_complete_with_events(self):
        def runner(job, ctx):
            ctx.log("start")
            ctx.progress(50, "1.0 MiB/s", "00:05")
            ctx.progress(100)

        manager = JobManager(runner)
        job = manager.create(**NEW)
        queue = manager.bus.subscribe(job.id)
        await manager.wait_idle()
        self.assertEqual((job.state, job.progress), ("completed", 100.0))
        self.assertIn("start", job.logs)
        self.assertIsNotNone(job.finished_at)
        events = drain(queue)
        states = [e["state"] for e in events if e["type"] == "state"]
        self.assertEqual(states, ["running", "completed"])
        self.assertTrue(any(e["type"] == "progress" for e in events))
        self.assertTrue(all(e["jobId"] == job.id for e in events))

    async def test_failure_is_classified_and_retry_works(self):
        def runner(job, ctx):
            if job.attempts == 1:
                raise RuntimeError("ERROR: HTTP Error 403: Forbidden")

        manager = JobManager(runner)
        job = manager.create(**NEW)
        await manager.wait_idle()
        self.assertEqual(job.state, "failed")
        self.assertIn("403", job.failure_reason)
        self.assertTrue(job.failure_fix)
        manager.retry(job.id)
        self.assertIsNone(job.failure_reason)
        await manager.wait_idle()
        self.assertEqual((job.state, job.attempts), ("completed", 2))

    async def test_pause_and_resume_running_job(self):
        def runner(job, ctx):
            if job.attempts == 1:
                while not ctx.should_stop():
                    time.sleep(0.005)
                raise JobInterrupted()

        manager = JobManager(runner)
        job = manager.create(**NEW)
        await asyncio.sleep(0.1)
        self.assertEqual(job.state, "running")
        manager.pause(job.id)
        await manager.wait_idle()
        self.assertEqual(job.state, "paused")
        manager.resume(job.id)
        await manager.wait_idle()
        self.assertEqual(job.state, "completed")

    async def test_cancel_running_job(self):
        def runner(job, ctx):
            while not ctx.should_stop():
                time.sleep(0.005)
            raise JobInterrupted()

        manager = JobManager(runner)
        job = manager.create(**NEW)
        await asyncio.sleep(0.1)
        manager.cancel(job.id)
        await manager.wait_idle()
        self.assertEqual(job.state, "cancelled")
        self.assertIsNotNone(job.finished_at)
        manager.retry(job.id)  # cancelled jobs can be retried
        self.assertEqual(job.state, "queued")
        manager.cancel(job.id)
        await manager.wait_idle()
        self.assertEqual(job.state, "cancelled")

    async def test_pause_queued_job_then_resume(self):
        gate = threading.Event()

        def runner(job, ctx):
            if job.title == "A":
                gate.wait(2)

        manager = JobManager(runner, max_concurrent=1)
        a = manager.create(**{**NEW, "title": "A"})
        b = manager.create(**{**NEW, "title": "B"})
        await asyncio.sleep(0.05)
        self.assertEqual((a.state, b.state), ("running", "queued"))
        manager.pause(b.id)
        self.assertEqual(b.state, "paused")
        gate.set()
        await manager.wait_idle()
        self.assertEqual((a.state, b.state), ("completed", "paused"))
        manager.resume(b.id)
        await manager.wait_idle()
        self.assertEqual(b.state, "completed")
        self.assertEqual(b.attempts, 1)  # the superseded run never executed

    async def test_cancel_queued_job(self):
        gate = threading.Event()

        def runner(job, ctx):
            if job.title == "A":
                gate.wait(2)

        manager = JobManager(runner, max_concurrent=1)
        manager.create(**{**NEW, "title": "A"})
        b = manager.create(**{**NEW, "title": "B"})
        await asyncio.sleep(0.05)
        manager.cancel(b.id)
        gate.set()
        await manager.wait_idle()
        self.assertEqual((b.state, b.attempts), ("cancelled", 0))

    async def test_concurrency_limit(self):
        lock, running, peak = threading.Lock(), [0], [0]

        def runner(job, ctx):
            with lock:
                running[0] += 1
                peak[0] = max(peak[0], running[0])
            time.sleep(0.03)
            with lock:
                running[0] -= 1

        manager = JobManager(runner, max_concurrent=2)
        for _ in range(5):
            manager.create(**NEW)
        await manager.wait_idle()
        self.assertEqual(peak[0], 2)
        self.assertTrue(all(j.state == "completed" for j in manager.list()))

    async def test_invalid_transitions_and_missing_job(self):
        manager = JobManager(lambda job, ctx: None)
        job = manager.create(**NEW)
        await manager.wait_idle()
        for action in (manager.pause, manager.resume, manager.cancel, manager.retry):
            with self.assertRaises(InvalidTransition):
                action(job.id)
        with self.assertRaises(JobNotFound):
            manager.get("nope")

    async def test_log_cap(self):
        def runner(job, ctx):
            for i in range(50):
                ctx.log(f"line {i}")

        manager = JobManager(runner, max_log_lines=10)
        job = manager.create(**NEW)
        await manager.wait_idle()
        self.assertEqual(len(job.logs), 10)
        self.assertEqual(job.logs[-1], "[done] Finished")


if __name__ == "__main__":
    unittest.main()
