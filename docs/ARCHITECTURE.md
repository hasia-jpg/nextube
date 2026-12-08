# Nextube: Architecture

> **Note (December 2026):** parts of this document describe an earlier plan that included user accounts, a PostgreSQL job table, separate worker pools, Redis and object storage. The project has since decided to have **no accounts** and **no database**: jobs live in memory, files on local disk for 24 hours, and visitors are anonymous browser sessions. Where this document disagrees, `BACKEND.md` ("Decisions") and `DEPLOYMENT.md` are current.

Version 0.1 (draft) · November 17, 2026

Requirements are in [PRD.md](PRD.md). This document describes how to build them.

## 1. Principles

- The browser never talks to YouTube. All extraction runs server-side in workers.
- The backend is Java 21 with Spring Boot. The API is thin; workers do the heavy work.
- yt-dlp and ffmpeg are the engines. Java starts them as external processes (no shell, arguments passed as a list) and parses their output.
- The three original Python tools are the behavioural specification, not a dependency. Their features, option names, output layout, status codes and tests are ported to Java.
- State lives in the database and object storage, never on a worker's local disk.

## 2. What we build on

The Python tools stay in the repository history, and a working Python prototype of the download service is kept in `reference/python-server/` as a test oracle until the port is finished.

| Asset | Behaviour to keep | Becomes in Java |
|---|---|---|
| **Playlist and Channel Downloader CLI** (Python, yt-dlp, ffmpeg) | Quality best/1080p/720p/480p/360p; audio-only mp3/m4a; .srt subtitles (manual first, then auto); embedded cover art, chapters and tags; speed limit; resume; retry passes; skip finished videos; repair of split audio/video files | `downloader` package: maps options to yt-dlp arguments (format selectors, subtitle flags, archive file), parses progress from `--progress-template` output, retries and repairs through ffmpeg. The reference server already defines the option names and job states |
| **YouTube Transcript Downloader** (Python, youtube-transcript-api) | Formats txt, md, json, srt, vtt; optional [mm:ss] timestamps; combined markdown per channel; language priority with any-language fallback; per-video status (ok, cached, disabled, no_transcript, unavailable, age_restricted, blocked, skipped, error); backoff and clean stop when blocked | `transcripts` package: fetches captions with yt-dlp (`--skip-download --write-subs --write-auto-subs`), parses them to segments, renders the formats and keeps the same statuses. There is no Java version of youtube-transcript-api, so parity is checked against the Python tool on a sample of videos before cutover |
| **YouTube Java Extractor** (Python; despite the name, the code is Python) | Scores each description line as code or prose, cuts out code regions, wraps snippets in a class; searches description, then pinned comment, then uploader comments; saves 01_title/Main.java | `code` package: reads description and comments from yt-dlp JSON (`--write-comments`), ports the line-scoring heuristic, adds language profiles and GitHub link collection. Sample descriptions become test fixtures |
| **Watch Skill** (oxbshw/watch-skill, Python, optional) | Frames, OCR and transcripts with timestamps | Stays a Python sidecar. The Java `ocr-worker` calls its CLI or REST API; nothing else in the system depends on Python |

## 3. System overview

```
 Browser (React + Vite SPA, Tailwind 4, shadcn/ui)
    |  HTTPS: REST + SSE (live progress)
    v
 API (Spring Boot 4, Java 21)  <---->  PostgreSQL (users, jobs, items, files, transcripts, code)
    |                          <---->  Redis (SSE fan-out between instances, rate limits)
    |  insert job rows
    v
 Worker processes (the same Spring Boot app, started with a worker profile; Docker)
   - media-worker : runs yt-dlp and ffmpeg processes (downloads, convert, repair)
   - light-worker : transcripts, code extraction, GitHub links
   - ocr-worker   : calls Watch Skill (optional Python sidecar, Beta)
    |
    v
 Object storage (S3-compatible)  <--  signed download URLs --> Browser

 Optional: egress proxy pool for YouTube requests
```

Workers claim jobs from the PostgreSQL job table with `SELECT ... FOR UPDATE SKIP LOCKED`, so no separate queue service is needed.

## 4. Components

| Component | Responsibility |
|---|---|
| Web app (repo root, `src/`) | UI, forms, library, queue, transcript viewer, theme, auth screens; subscribes to job events over SSE. A static single-page app served from a CDN or the reverse proxy |
| API (`server/`, Spring MVC) | Authentication, URL inspection, job creation and control, library queries, signed URL generation, quotas and rate limits |
| Job table (PostgreSQL) | Durable queue with retry scheduling and per-pool job types; workers poll with SKIP LOCKED |
| Redis | Fans progress events out to every API instance for SSE; backs rate limits |
| media-worker | Runs the downloader and converter; writes files to object storage; reports progress |
| light-worker | Runs the transcript and code-extractor modules; stores results in PostgreSQL and storage |
| ocr-worker | Isolated pool that calls the Watch Skill sidecar; larger CPU and memory; only for P2 Beta jobs |
| PostgreSQL | Source of truth for users, jobs, per-item status, files, transcripts, snippets, settings |
| Object storage | Videos, audio, subtitles, transcripts, ZIP bundles; per-user prefixes |
| Java packages (`dev.nextube.*`) | `core` (pure logic: URLs, inspect mapping, error codes), `process` (external process runner), `ytdlp`, `inspect`, `system`, `api`; later `downloader`, `transcripts`, `code`, `convert`, `jobs`, `storage`, `auth` |

## 5. Recommended technology

| Layer | Choice | Reason |
|---|---|---|
| Language and runtime | Java 21 LTS (virtual threads for process and I/O handling) | Required for the project; virtual threads suit many concurrent external processes |
| Framework | Spring Boot 4.1.x (Spring Framework 7), Maven | Current stable line; Boot 4 uses technology-specific starters (`spring-boot-starter-webmvc`, not `-web`) |
| Web and realtime | Spring MVC, `SseEmitter` for server-sent events | One-way progress stream, simpler than WebSockets |
| Security | Spring Security (sessions with CSRF protection, OAuth later) | Standard, well reviewed |
| Data | Spring Data JPA (Hibernate), PostgreSQL, Flyway migrations | Relational data plus full-text search for transcripts |
| Jobs | PostgreSQL job table with SKIP LOCKED, worker loops on virtual threads | No extra infrastructure; survives restarts |
| Cache and limits | Redis (Spring Data Redis), Bucket4j for rate limits | Shared across API instances |
| Storage | AWS SDK for Java v2 S3 client (AWS S3, Cloudflare R2 or MinIO) | Signed URLs, lifecycle rules for retention |
| Media | yt-dlp and ffmpeg as external processes via `ProcessRunner` | Already the engines of the original tools |
| Frontend | React 19 + Vite SPA (TypeScript), Tailwind CSS 4, shadcn/ui on Base UI; React Router and TanStack Query to be added | Delivered from Figma Make into the repo root; see [FRONTEND.md](FRONTEND.md) |
| Tests | JUnit 5, Testcontainers (PostgreSQL, Redis, MinIO) | Real dependencies in integration tests |
| Observability | Spring Boot Actuator, Micrometer to Prometheus, Sentry | Spot extraction breakage early |
| Packaging | Docker per service on an Eclipse Temurin 21 JRE base, with yt-dlp and ffmpeg installed | Reproducible tool versions |

## 6. Porting the tools to Java

The port is done one tool at a time, behind small interfaces, with the Python implementation as the oracle.

- **Pure logic first.** Anything that does not touch the network or a process lives in `dev.nextube.core` with no framework dependencies, so it can be unit tested quickly. URL classification and the inspect mapping are already ported this way.
- **One process runner.** `ProcessRunner` starts a program without a shell, drains stdout and stderr on separate virtual threads, enforces a timeout and kills the process on expiry. Every yt-dlp and ffmpeg call goes through it.
- **Errors are data.** yt-dlp's stderr is classified into a `ReasonCode` (private, unavailable, age_restricted, members_only, blocked, timeout, and so on). Each code has an HTTP status and a plain-language message the UI can show.
- **Progress events.** Modules report through a small event sink (`item_started`, `progress`, `item_done`, `item_failed`, `log`); the worker persists them and publishes them to Redis for SSE.
- **Parity tests.** For each Python test there is a JUnit test with the same inputs and expected outputs. The Python tool and the Java code are also run on a fixed sample of real videos, and the results are compared before the Python version is retired.
- **Order of work.** URLs and inspect (done), download options and runner, job queue and SSE, transcripts, code extraction, conversion.

## 7. Job lifecycle

1. The user pastes a link; the API calls `inspect` and returns a preview (no job yet).
2. The user selects items and options; the API validates, stores a job and per-item rows (status queued) and enqueues it in the right pool.
3. A worker claims the job from the job table (`FOR UPDATE SKIP LOCKED`), runs the module, writes artifacts to storage and updates item rows as events arrive.
4. Events are published to Redis; each API instance streams them to the browser with `SseEmitter`.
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
- **CI/CD:** run `mvn verify` (unit tests, Testcontainers integration tests) and a fake-yt-dlp suite on every push; build and deploy containers on merge.
