"""API tests. They need fastapi and httpx (pip install -e ".[dev]"); skipped otherwise."""
import time

import pytest

pytest.importorskip("fastapi")
pytest.importorskip("httpx")

from fastapi.testclient import TestClient  # noqa: E402

from nextube_server.app import create_app  # noqa: E402
from nextube_server.config import Settings  # noqa: E402

VID = "dQw4w9WgXcQ"


def fake_inspector(url, **kwargs):
    return {
        "kind": "playlist", "url": url, "title": "Java Course", "channel": "Bro Code",
        "thumbnail": "", "itemCount": 1, "truncated": False,
        "items": [{"id": VID, "index": 1, "title": "Intro", "duration": "2:05", "publishedAt": "",
                   "sizeEstimate": "", "hasCaptions": None, "isShort": False, "isLive": False,
                   "alreadyDownloaded": False, "thumbnail": ""}],
    }


def make_client(runner=None):
    app = create_app(Settings(), inspector=fake_inspector, runner=runner or (lambda job, ctx: ctx.log("hi")))
    return TestClient(app)


def wait_for(client, job_id, state, timeout=3.0):
    end = time.time() + timeout
    while time.time() < end:
        data = client.get(f"/api/jobs/{job_id}").json()
        if data["state"] == state:
            return data
        time.sleep(0.02)
    raise AssertionError(f"job never reached {state}: {data}")


def test_health_and_status():
    with make_client() as client:
        assert client.get("/api/health").json() == {"status": "ok"}
        status = client.get("/api/system/status").json()
        assert set(status) == {"ytDlp", "ffmpeg"}


def test_inspect_rejects_non_youtube():
    with make_client() as client:
        assert client.post("/api/inspect", json={"url": "https://example.com/x"}).status_code == 422


def test_inspect_returns_camel_case():
    with make_client() as client:
        res = client.post("/api/inspect", json={"url": f"https://www.youtube.com/playlist?list=PLZPZq0r_RZOOkUQbat8LyQii36cJf2SWQ"})
        assert res.status_code == 200
        body = res.json()
        assert body["itemCount"] == 1 and body["items"][0]["alreadyDownloaded"] is False


def test_job_lifecycle():
    with make_client() as client:
        res = client.post("/api/jobs", json={
            "url": f"https://youtu.be/{VID}", "title": "Intro",
            "options": {"quality": "720p", "subtitleLangs": ["en"], "speedLimit": "2M"}})
        assert res.status_code == 201
        job = res.json()
        assert job["sourceType"] == "Video" and job["formatLabel"] == "720p · MP4 · EN subs"
        done = wait_for(client, job["id"], "completed")
        assert done["progress"] == 100
        assert client.get("/api/jobs").json()[0]["id"] == job["id"]
        assert client.post(f"/api/jobs/{job['id']}/pause").status_code == 409


def test_validation_and_not_found():
    with make_client() as client:
        assert client.post("/api/jobs", json={"url": "https://example.com"}).status_code == 422
        bad = client.post("/api/jobs", json={"url": f"https://youtu.be/{VID}", "options": {"quality": "4k"}})
        assert bad.status_code == 422
        bad = client.post("/api/jobs", json={"url": f"https://youtu.be/{VID}", "options": {"speedLimit": "fast"}})
        assert bad.status_code == 422
        assert client.get("/api/jobs/missing").status_code == 404


def test_sse_stream_ends_on_completion():
    with make_client() as client:
        job = client.post("/api/jobs", json={"url": f"https://youtu.be/{VID}"}).json()
        with client.stream("GET", f"/api/jobs/{job['id']}/events") as res:
            text = "".join(res.iter_text())
        assert "event: snapshot" in text
        assert '"completed"' in text
