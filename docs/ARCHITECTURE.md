# Nextube: Architecture

Version 0.2 · December 7, 2026. Replaces the draft of November 17, which assumed user accounts, PostgreSQL, Redis, object storage and separate worker pools. None of those exist now. Requirements are in [PRD.md](PRD.md); current build state is in [BACKEND.md](BACKEND.md); running it is in [DEPLOYMENT.md](DEPLOYMENT.md).

## 1. Principles

- The browser never talks to YouTube. All extraction runs on the server.
- Nobody signs in. A browser is an anonymous session, and it only ever sees its own jobs and files.
- Nothing is stored for long. Jobs live in memory and files on local disk; both are deleted 24 hours after a job finishes.
- yt-dlp, ffmpeg and Deno are the engines. Java starts them as external processes (no shell, arguments passed as a list) and parses their output.
- The three original Python tools are the behavioural specification, not a dependency. Their features, option names, status codes and tests are ported to Java.
- One backend instance. That is what keeps the design this small, and it is a known limit (section 9).

## 2. What we build on

The downloader is ported. The transcript and code tools are still to port; fetch their repositories again for that. A Python prototype of the download service is kept in `reference/python-server/` as a test oracle; do not extend it.

| Asset | Behaviour to keep | Becomes in Java |
|---|---|---|
| **Playlist and Channel Downloader CLI** (Python, yt-dlp, ffmpeg) | Quality best/1080p/720p/480p/360p; audio-only mp3/m4a; .srt subtitles (manual first, then auto); embedded cover art, chapters and tags; speed limit; resume; retry passes; skip finished videos; repair of split audio/video files | `downloader` package: maps options to yt-dlp arguments (format selectors, subtitle flags, archive file), parses progress from `--progress-template` output, retries and repairs through ffmpeg. The reference server already defines the option names and job states |
| **YouTube Transcript Downloader** (Python, youtube-transcript-api) | Formats txt, md, json, srt, vtt; optional [mm:ss] timestamps; combined markdown per channel; language priority with any-language fallback; per-video status (ok, cached, disabled, no_transcript, unavailable, age_restricted, blocked, skipped, error); backoff and clean stop when blocked | `transcripts` package: fetches captions with yt-dlp (`--skip-download --write-subs --write-auto-subs`), parses them to segments, renders the formats and keeps the same statuses. There is no Java version of youtube-transcript-api, so parity is checked against the Python tool on a sample of videos before cutover |
| **YouTube Java Extractor** (Python; despite the name, the code is Python) | Scores each description line as code or prose, cuts out code regions, wraps snippets in a class; searches description, then pinned comment, then uploader comments; saves 01_title/Main.java | `code` package: reads description and comments from yt-dlp JSON (`--write-comments`), ports the line-scoring heuristic, adds language profiles and GitHub link collection. Sample descriptions become test fixtures |
| **Watch Skill** (oxbshw/watch-skill, Python, optional) | Frames, OCR and transcripts with timestamps | Optional and likely dropped. If kept, it stays a Python sidecar that the backend calls; nothing else depends on Python |

## 3. System overview

```
 Browser (React SPA, session id in localStorage)
    |  /api/*  (REST, plus SSE for live job events)
    v
 Spring Boot API (Java 21), one instance
    |-- JobManager        job state in memory, at most N running at once
    |-- DownloadRunner    builds yt-dlp arguments, parses progress, retries
    |-- ProcessRunner     starts yt-dlp / ffmpeg / deno without a shell
    |-- JobStorage        <data-dir>/sessions/<hash of session>/<jobId>/files
    |-- Janitor           deletes expired jobs, orphan folders, over-quota data
    v
 Local disk (data-dir)       External tools: yt-dlp, ffmpeg, Deno
```

In production the static frontend is on Vercel and forwards `/api` to the backend container, so the browser sees one origin.

## 4. Components

| Component | Responsibility |
|---|---|
| Web app (`src/`) | UI, forms, queue, file lists, theme. Keeps a random session id and sends it as `X-Nextube-Session`; follows jobs live over SSE. A static single-page app |
| API (`server/`, Spring MVC) | URL inspection, job creation and control, signed file links, ZIP streaming, rate limits, tool status |
| `core` | Pure logic with no framework: URL classification, inspect mapping, download options and arguments, formatting, error classification |
| `process`, `ytdlp`, `download` | Process runner, yt-dlp calls, the download runner with progress and retry passes |
| `jobs` | `JobManager` (the only holder of job state), failure advice, `Janitor`, per-session and per-address limits |
| `storage` | Per-job folders, safe path resolution, HMAC-signed links, ZIP, disk quotas |
| `transcripts` | Subtitle parser, language chooser, renderers, runner; a transcript is a job type in the same manager. `code` finds code and GitHub links in descriptions and comments, as the third job type |
| `convert` | ffmpeg conversion of a finished job's files into a new job; inputs are resolved with the same safe path check as downloads |

## 5. Technology choices

| Area | Choice | Why |
|---|---|---|
| Language and framework | Java 21, Spring Boot 4.1.2, Maven | Virtual threads for process handling, familiar stack |
| Jobs | In-memory `JobManager`, a bounded number run at once | No database to run; the data is short-lived anyway |
| Realtime | Server-Sent Events (`SseEmitter`) | One-way progress, works through proxies |
| Storage | Local disk, one folder per job | Nothing else needed with a single instance |
| Rate limits | In-process, per address and per session | Enough for one instance |
| Frontend | React 19, Vite, TypeScript, Tailwind 4, pnpm | From the Figma design |
| Tests | JUnit 5; a fake or live yt-dlp only where noted | Pure logic is tested without processes |
| Packaging | One Docker image (Temurin 21 JRE, yt-dlp, ffmpeg, Deno) | Reproducible tool versions |

## 6. Porting the tools to Java

The port is done one tool at a time, behind small interfaces, with the Python implementation as the oracle.

- **Pure logic first.** Anything that does not touch the network or a process lives in `dev.nextube.core` with no framework dependencies, so it can be unit tested quickly. URL classification and the inspect mapping are already ported this way.
- **One process runner.** `ProcessRunner` starts a program without a shell, drains stdout and stderr on separate virtual threads, enforces a timeout and kills the process on expiry. Every yt-dlp and ffmpeg call goes through it.
- **Errors are data.** yt-dlp's stderr is classified into a `ReasonCode` (private, unavailable, age_restricted, members_only, blocked, timeout, and so on). Each code has an HTTP status and a plain-language message the UI can show.
- **Progress events.** Modules report through a small event sink (`item_started`, `progress`, `item_done`, `item_failed`, `log`); the job manager keeps them on the job and streams them to the browser over SSE.
- **Parity tests.** For each Python test there is a JUnit test with the same inputs and expected outputs. The Python tool and the Java code are also run on a fixed sample of real videos, and the results are compared before the Python version is retired.
- **Order of work.** URLs and inspect, download options and runner, job queue and SSE, file delivery and clean-up (all done); then transcripts, code extraction, conversion.

## 7. Job lifecycle

1. The user pastes a link; `POST /api/inspect` returns a preview (no job yet).
2. The user selects videos and options; `POST /api/jobs` validates them, checks the visitor's limits and disk space, and creates a queued job in memory.
3. `JobManager` starts it when a slot is free. `DownloadRunner` runs yt-dlp into the job's folder, with retry passes, and reports throttled progress.
4. Events (`snapshot`, `state`, `progress`, `log`) go to the browser over SSE. The stream ends when the job completes, fails or is cancelled.
5. On finish the job is completed or failed; a failure carries a reason code and a suggested fix. Files are listed by `GET /api/jobs/{id}/files` with signed links and a ZIP link.
6. The `Janitor` deletes the job and its files 24 hours after it finished.

**States:** queued, running, paused, completed, failed, cancelled. **Pause** stops the process but keeps partial files; **resume** and **retry** continue with yt-dlp's resume and the job's own archive file, so finished videos are skipped. **Job types** today: download, transcript, code and convert (`type` in `POST /api/jobs`). Planned: github_fetch.

## 8. Interfaces

| Endpoint | Purpose |
|---|---|
| `POST /api/inspect` | Preview a video, playlist or channel |
| `POST /api/jobs`, `GET /api/jobs`, `GET /api/jobs/{id}` | Create, list and read the session's jobs |
| `POST /api/jobs/{id}/pause`, `resume`, `cancel`, `retry` | Control a job |
| `GET /api/jobs/{id}/events` | Live events over SSE (session id as a query parameter) |
| `GET /api/jobs/{id}/files` | Finished files with signed links, plus a ZIP link |
| `GET /api/files/{token}` | Serves a signed link; no header needed |
| `DELETE /api/jobs/{id}` | Remove a finished job and its files |
| `GET /api/system/status` | yt-dlp, ffmpeg and Deno readiness and versions |
| `PUT`, `GET`, `DELETE /api/cookies` | The session's cookies.txt (cleaned, expires in 24 hours) |

All job endpoints need the `X-Nextube-Session` header. A job that belongs to another session is answered exactly like one that does not exist (`404 job_not_found`). Errors have one shape: `{"code", "message"}`. Transcript, code and convert endpoints do not exist yet.

## 9. Storage and layout

Each job has a folder named by a hash of the session id, so the session id (which works like a password) never appears in a path or link: `<data-dir>/sessions/<sha256(session)[0..32]>/<jobId>/files/...` plus the job's `archive.txt`. Retention is 24 hours after a job finishes; folders no job points at (the job list is empty after a restart) are removed once they are 15 minutes old; the oldest finished jobs go first if a disk cap is passed (3 GiB per visitor, 20 GiB per server). Delivery uses 10-minute HMAC-signed links; ZIPs are streamed with no temporary file.

**Known limits, accepted on purpose:** a restart or deploy loses the queue and stops running downloads; only one instance can run; disk use is measured by walking folders. If this is ever reconsidered, `JobManager` is the one place that holds job state.

## 10. Security and privacy

- **Anonymous sessions:** a random UUID per browser is the only access control, so it is never logged by the app and never put in a path. Limits per visitor and per address stop one person from using the whole server.
- **Cookies:** an uploaded `cookies.txt` is cleaned down to YouTube and Google cookies, stored under a hash of the session id with owner-only permissions, expires after 24 hours and can be deleted at any time. Each run gets its own copy in the job folder, deleted when the run ends. Never logged or echoed in errors. The UI explains that cookies grant access to a YouTube account and recommends a secondary account.
- **Input validation:** only YouTube links are accepted (other hosts, user-info and custom ports are rejected); file names go through `safeName`; `selectedIds` must look like video ids.
- **File serving:** always as downloads (`attachment`, `nosniff`); a path is refused unless it is a plain, visible file inside the job's `files` folder, after following symlinks; partial and hidden files are never served.
- **Abuse protection:** per-address rate limits (needs the real client address, see `trust-forwarded-for` in `DEPLOYMENT.md`), per-session and server-wide job limits, and per-job size, count and duration caps.
- **Processes:** no shell, arguments as a list, timeouts, whole-tree kill; the container runs as a non-root user.

## 11. YouTube blocking and resilience

- Requests from data-centre IPs are often rate-limited. Use low parallelism and delays by default, stop cleanly on a block, and resume on the next run.
- Support an optional egress proxy configured by the operator; keep any user-facing proxy field off unless allowed.
- Keep yt-dlp current: it breaks when YouTube changes. Deno must be installed, because yt-dlp needs a JavaScript runtime for YouTube. Rebuild the image to upgrade, and keep a smoke test (see `DEPLOYMENT.md`).
- Report `blocked` as a temporary state with a retry hint, not as a plain failure.

## 12. Deployment

- **Environments:** local (backend with `mvn spring-boot:run`, frontend with `pnpm dev`) and one production container behind the Vercel rewrite.
- **Services:** the web app and one API container. No database, cache or object storage.
- **Scaling:** vertical only (more CPU and disk). Horizontal scaling would first need a shared job store, which is a design change.
- **CI/CD:** GitHub Actions (`.github/workflows/`): `mvn verify`, `pnpm check:lib`, `pnpm build` and a container smoke test (`scripts/smoke-container.sh`) on every push, and a weekly rebuild against the newest yt-dlp with a live read of one public video (`ytdlp-weekly.yml`). Deployment itself is manual: build the image, run it on a container host, point the Vercel rewrite at it.
