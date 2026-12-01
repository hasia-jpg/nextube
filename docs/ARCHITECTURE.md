# Nextube: Architecture

Version 0.1 (draft) · November 17, 2026

Requirements are in [PRD.md](PRD.md). This document describes how to build them.

## 1. Principles

- The browser never talks to YouTube. All extraction runs server-side in workers.
- The API is thin; the queue and workers do the heavy work.
- Existing tools are wrapped as Python packages behind one internal interface, not called as shell commands.
- State lives in the database and object storage, never on a worker's local disk.

## 2. What we build on

| Asset | What it does today | What the web product exposes | Work needed |
|---|---|---|---|
| **Playlist and Channel Downloader CLI** (Python 3.10+, yt-dlp, ffmpeg, click, mutagen) | Downloads playlists, channels and videos; quality best/1080p/720p/480p/360p; audio-only mp3/m4a; .srt subtitles (manual first, then auto); embeds cover art, chapters and tags; rate limit; resume; retry passes for .part files; archive file (downloaded.txt) to skip finished videos; repair of split audio/video files; history and config JSON; batch URL file | Download options, range and since-date, channel tabs, queue, history, automatic repair | Remove Windows-specific paths (%APPDATA%, setup.bat) and console output; turn commands into library functions that emit progress events. Its tests already run on Windows and Linux |
| **YouTube Transcript Downloader** (Python 3.9+, youtube-transcript-api, yt-dlp) | Transcripts for a video, playlist or channel; txt, md, json, srt, vtt; optional [mm:ss] timestamps; combined markdown per channel; language priority with fallback; parallel workers, delay, retries, proxy; index.csv status per video (ok, cached, disabled, no_transcript, unavailable, age_restricted, blocked, skipped, error) | Transcripts screen, status badges, searchable viewer, exports | Return structured records instead of only files; store per-video status in the database; keep backoff and clean-stop behaviour when YouTube blocks an IP |
| **YouTube Java Extractor** (Python, yt-dlp; despite the name, the code is Python) | Scores each description line as code or prose, cuts out code regions, wraps snippets in a class if needed; searches description, then pinned comment, then uploader comments; playlist range; saves 01_title/Main.java, with description.txt when nothing is found | Code Extractor screen with source badges, editor-style preview, ZIP export | Generalise the Java-only patterns into per-language profiles; add GitHub link collection |
| **Watch Skill** (oxbshw/watch-skill, MIT, Python 3.11 to 3.13, CLI/MCP/REST) | Indexes video into timestamped frames, OCR text and transcripts; answers questions with cited timestamps; needs ffmpeg 5.1+, optional OCR and Whisper extras with model downloads | Optional Beta module, "Find code on screen (OCR)" | Evaluate before committing; run in a separate worker class so it never slows normal jobs |

## 3. System overview

```
 Browser (React + Vite SPA, Tailwind 4, shadcn/ui)
    |  HTTPS: REST + SSE (live progress)
    v
 API service (FastAPI)  <---->  PostgreSQL (users, jobs, items, files, transcripts, code)
    |                    <---->  Redis (queues, pub/sub, rate limits)
    |  enqueue
    v
 Worker pools (Python, Docker)
   - media-worker   : yt-dlp + ffmpeg (downloads, convert, repair)
   - light-worker   : transcripts, code extraction, GitHub links
   - ocr-worker     : Watch Skill (optional, Beta)
    |
    v
 Object storage (S3-compatible)  <--  signed download URLs --> Browser

 Optional: egress proxy pool for YouTube requests
```

## 4. Components

| Component | Responsibility |
|---|---|
| Web app (repo root, `src/`) | UI, forms, library, queue, transcript viewer, theme, auth screens; subscribes to job events over SSE. A static single-page app served from a CDN or the reverse proxy |
| API service | Authentication, URL inspection, job creation and control, library queries, signed URL generation, quotas and rate limits |
| Queue (Redis) | Job queues per worker pool, retry scheduling, pub/sub for progress events |
| media-worker | Runs the downloader and converter; writes files to object storage; reports progress |
| light-worker | Runs the transcript and code-extractor modules; stores results in PostgreSQL and storage |
| ocr-worker | Isolated pool for Watch Skill; larger CPU and memory; only for P2 Beta jobs |
| PostgreSQL | Source of truth for users, jobs, per-item status, files, transcripts, snippets, settings |
| Object storage | Videos, audio, subtitles, transcripts, ZIP bundles; per-user prefixes |
| nextube_core | Internal Python package wrapping the three CLIs (section 6) |

## 5. Recommended technology

| Layer | Choice | Reason |
|---|---|---|
| Frontend | React 19 + Vite SPA (TypeScript), Tailwind CSS 4, shadcn/ui on Base UI, lucide-react; React Router and TanStack Query to be added | Delivered from Figma Make into the repo root; see [FRONTEND.md](FRONTEND.md) |
| API | FastAPI (Python) | Same language as all existing tools; async; typed models |
| Queue | Redis with arq or Celery | Simple, reliable, supports retries and priorities |
| Database | PostgreSQL | Relational data plus full-text search for transcripts |
| Storage | S3-compatible (AWS S3, Cloudflare R2 or MinIO) | Signed URLs, lifecycle rules for retention |
| Media | yt-dlp, ffmpeg, mutagen | Already used by the CLIs |
| Transcripts | youtube-transcript-api, yt-dlp | Already used |
| Realtime | Server-Sent Events | One-way progress stream, simpler than WebSockets |
| Packaging | Docker per service; docker compose locally; managed container platform in production | Reproducible ffmpeg and yt-dlp versions |
| Observability | Structured JSON logs, Prometheus metrics, Sentry | Spot extraction breakage early |

## 6. Wrapping the existing tools

Create one internal package, `nextube_core`, with three modules and a shared event interface:

- **downloader**: refactor the CLI commands into functions such as `inspect(url)` and `download(url, options, on_event)`. Replace console printing with events (`item_started`, `progress`, `item_done`, `item_failed`, `log`). Keep the archive, retry-pass, repair and format-selection logic unchanged, and move the Windows config and history files into the database.
- **transcripts**: expose `fetch_transcript(video_id, langs, any_lang)` returning structured snippets and a status; keep error classification and the backoff and clean-stop behaviour when YouTube blocks the IP.
- **code_extractor**: keep the line-scoring approach but load per-language profiles (patterns, class-wrapping rules, file extension). Output: snippets with source (description, pinned comment, uploader comment), language and confidence.
- **events**: a small interface so any module can report progress to the worker, which publishes it to Redis for the API and SSE.

The existing pytest suites move into the package and keep running in CI, including the weekly run against the latest yt-dlp.

## 7. Job lifecycle

1. The user pastes a link; the API calls `inspect` and returns a preview (no job yet).
2. The user selects items and options; the API validates, stores a job and per-item rows (status queued) and enqueues it in the right pool.
3. A worker claims the job, runs the module, writes artifacts to storage and updates item rows as events arrive.
4. Events are published to Redis; the API streams them to the browser over SSE.
5. On finish, the job becomes completed, partial (some items failed) or failed; failed items carry a reason code and a suggested fix.
6. Re-running the same job skips finished items using the stored archive of video IDs (the equivalent of downloaded.txt).

**Job types:** download, transcript, code_extract, convert, github_fetch, ocr_code (Beta).

**Pause and resume:** pause stops the worker process but keeps partial files; resume restarts with yt-dlp's continue option so no data is lost.

## 8. Data model

| Table | Key fields |
|---|---|
| users | id, email, password hash or OAuth id, quota, created_at |
| sources | id, user_id, type (video, playlist, channel), youtube_id, title, channel, item_count |
| jobs | id, user_id, source_id, type, options (JSON), status, progress, error_code, created_at, finished_at |
| job_items | id, job_id, video_id, title, position, status, reason_code, attempts |
| files | id, user_id, source_id, video_id, kind (video, audio, subtitle, transcript, code, zip), path, size, format, created_at, expires_at |
| transcripts | id, video_id, language, kind (manual, auto), segments (JSON), tsvector for search |
| code_snippets | id, video_id, language, origin (description, pinned_comment, uploader_comment), content, file_id |
| linked_resources | id, video_id, type (github, other), url, origin, fetched_file_id |
| user_settings | user_id, defaults (JSON), cookie_blob_id |
| cookie_blobs | id, user_id, ciphertext, created_at |
| job_events | job_id, ts, level, message (kept short term for the log console) |

## 9. API surface

| Method and path | Purpose |
|---|---|
| `POST /api/auth/signup`, `login`, `logout`; `GET /api/auth/me` | Email accounts and session (OAuth later) |
| `POST /api/inspect` | Resolve a URL and return a preview and item list |
| `POST /api/jobs` | Create a job (type, url, options, selected items) |
| `GET /api/jobs`, `GET /api/jobs/{id}` | List jobs; job detail with per-item status |
| `POST /api/jobs/{id}/pause`, `resume`, `cancel`, `retry` | Job control |
| `GET /api/jobs/{id}/events` | SSE stream of progress and log events |
| `GET /api/library` | Folders and files with filters and search |
| `GET /api/files/{id}/download` | Redirect to a short-lived signed URL |
| `POST /api/files/zip` | Bundle selected files into a ZIP job |
| `POST /api/convert` | Create a convert job from library files |
| `GET /api/transcripts/{video_id}` | Transcript with segments |
| `GET /api/search/transcripts?q=` | Full-text search (P1) |
| `GET /api/code/{video_id}` | Extracted snippets and linked resources |
| `POST /api/cookies`, `DELETE /api/cookies` | Upload or remove cookies |
| `GET /api/history` | Finished jobs for the History screen |
| `GET /api/system/status` | yt-dlp and ffmpeg versions, queue health |

## 10. Storage and layout

Object keys mirror the CLI layout so exports feel familiar: `users/{userId}/{Source Name}/001 - Title [videoId].mp4`, with sibling subtitle, transcript and code folders. Audio-only downloads go to a separate `(audio)` folder. Lifecycle rules delete files after a retention window (30 days suggested) unless the user pins them; the storage meter shows remaining quota. Downloads to the user's device stream from signed URLs, and multi-file exports are bundled into ZIPs by a worker.

## 11. Security and privacy

- **Cookies:** encrypted with a server-side key (envelope encryption via a KMS), decrypted only into a temporary in-memory location for one job, then wiped; never written to logs; deletable at any time. The UI explains that cookies grant access to a YouTube account and recommends a secondary account.
- **Input validation:** accept only YouTube and public GitHub URLs; block internal network addresses (SSRF protection); sanitise file names.
- **Access control:** every query is scoped by user_id; signed URLs expire in minutes.
- **Abuse protection:** per-user and per-IP rate limits, job size caps, email verification before large jobs, CAPTCHA on sign-up.
- **Isolation:** workers run as non-root containers with minimal credentials; the OCR pool is sandboxed separately.

## 12. YouTube blocking and resilience

- Transcript requests from cloud IPs are often rate-limited. Use low parallelism and delays by default, a clean stop on blocks, and resumption on the next run (as the transcript tool does).
- Support an optional egress proxy pool configured by the operator; keep the user-facing proxy field disabled unless allowed.
- Pin yt-dlp, run the weekly compatibility test, and ship a one-click admin upgrade with automatic rollback if smoke tests fail.
- Report `blocked` to the user as a temporary state with an automatic retry time, not as a failure.

## 13. Deployment

- **Environments:** local (docker compose with MinIO), staging, production.
- **Services:** web, api, media-worker, light-worker, ocr-worker (optional), Redis, PostgreSQL, object storage.
- **Scaling:** autoscale worker pools on queue depth; keep media workers on disks with enough scratch space for merges.
- **CI/CD:** run unit tests, lint and a fake-yt-dlp integration suite on every push; build and deploy containers on merge.
