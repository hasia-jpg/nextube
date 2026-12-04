# Nextube Python server (reference implementation)

> Superseded by the Java backend in `../../server`. Kept as the behavioural reference and test oracle while the download, transcript and code-extraction features are ported to Java. Do not extend it; delete it once the port is complete.

FastAPI API plus the tool logic (`nextube_core`) that powers downloads. Current status: **inspect and download jobs work end to end in memory** (no database, no accounts yet).

## Requirements

- Python 3.10 or newer
- ffmpeg on your PATH (needed to merge video and audio, convert subtitles and make MP3s). On Windows: `winget install Gyan.FFmpeg`, then open a new terminal.

## Run it (Windows PowerShell)

```powershell
cd reference/python-server
python -m venv .venv
.venv\Scripts\Activate.ps1
pip install -e ".[dev]"
uvicorn nextube_server.main:app --reload --port 8000
```

On macOS or Linux, activate with `source .venv/bin/activate` instead.

API docs open at http://127.0.0.1:8000/docs. Then, in another terminal at the repo root, run `pnpm dev`; the frontend proxies `/api` to the Java server on port 8080 by default; to use this reference server instead, start the frontend with `NEXTUBE_API_URL=http://127.0.0.1:8000 pnpm dev`.

Settings come from environment variables (see `.env.example`); load a file with `uvicorn nextube_server.main:app --env-file .env`. Downloads go to `NEXTUBE_DATA_DIR` (default `server/data`).

## Test

```powershell
python -m unittest discover -s tests -t .      # logic tests, no extra packages needed
pytest                                          # includes the API tests (needs the dev extras)
```

## Endpoints

| Method and path | Purpose |
|---|---|
| `GET /api/health` | Liveness check |
| `GET /api/system/status` | yt-dlp version and whether ffmpeg is installed |
| `POST /api/inspect` | Preview a video, playlist or channel without downloading |
| `POST /api/jobs` | Create a download job |
| `GET /api/jobs`, `GET /api/jobs/{id}` | List jobs, job detail |
| `POST /api/jobs/{id}/pause`, `resume`, `cancel`, `retry` | Job control (409 if the state does not allow it) |
| `GET /api/jobs/{id}/events` | Server-Sent Events: `snapshot`, then `state`, `progress`, `log` |

JSON uses camelCase to match `src/types/nextube.ts`. Job states: `queued`, `running`, `paused`, `completed`, `failed`, `cancelled`.

### Example

```powershell
curl -X POST http://127.0.0.1:8000/api/inspect -H "Content-Type: application/json" `
  -d '{"url":"https://www.youtube.com/playlist?list=PL..."}'

curl -X POST http://127.0.0.1:8000/api/jobs -H "Content-Type: application/json" `
  -d '{"url":"https://youtu.be/dQw4w9WgXcQ","title":"Test","options":{"quality":"720p","subtitleLangs":["en"]}}'
```

## Layout

```
nextube_core/    pure tool logic: urls, formats, ydl_opts, inspector, downloader, errors, util
nextube_server/  FastAPI app, schemas, in-memory job manager, config
tests/           unit tests (fake yt-dlp, no network)
```

## Known limits (by design for this first version)

- Jobs and logs live in memory and are lost on restart; PostgreSQL and Redis come next (see `docs/ARCHITECTURE.md`).
- One local user; no sign-in, quotas or per-user folders yet.
- Only `download` jobs exist. Transcripts, code extraction and conversion are the next job types.
- Progress for a playlist is estimated per item; yt-dlp downloads video and audio separately, so the bar can step back slightly within one item.
- Files are written to local disk; object storage and signed download links are not built yet, so there is no endpoint to fetch finished files.
