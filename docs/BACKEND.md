# Nextube: Backend status

Version 0.2 · The backend is Java 21 with Spring Boot, in `server/` (see `server/README.md` to run it). A Python prototype of the download service is kept in `reference/python-server/` as the behavioural reference while features are ported; do not extend it.

## Built so far (Java)

| Area | State |
|---|---|
| URL detection | Video, playlist, channel (@handle, /channel, /c, /user), Shorts, live, embed, youtu.be; a video link with a playlist becomes the playlist; auto-generated mix lists (RD...) are treated as single videos; every non-YouTube host, user-info and custom port is rejected |
| Inspect | `POST /api/inspect` previews a video, playlist or channel (optional Shorts and live tabs) with the same JSON as the frontend's `PlaylistVideoItem`; deduplicates across tabs, caps at 500 items and sets `truncated` |
| Errors | yt-dlp failures become a code, HTTP status and plain-language message (private, unavailable, age_restricted, members_only, blocked, timeout, tool_missing, no_videos, invalid_url) in one response shape: `{"code", "message"}` |
| Tool status | `GET /api/system/status` reports whether yt-dlp and ffmpeg can run, with versions |
| External processes | `ProcessRunner`: no shell, arguments as a list, concurrent stream draining, timeout with kill |
| Download options | `DownloadOptions` (record, same option names, defaults and validation as the Python schemas; bad values give `invalid_options`, HTTP 400), `DownloadFormats` (quality selectors, speed limit, job label), `DownloadArgs` (options to yt-dlp command-line arguments, no shell). Pure Java in `core` |
| Formatting | Sizes, speeds, ETAs and `safeName` (folder names that cannot escape the library) added to `Formatting` |
| Download runner | `DownloadRunner` (package `download`, no Spring): builds the yt-dlp command from `DownloadArgs`, runs retry passes, turns `--progress-template` lines (`ProgressLine`) into throttled progress reports, stops on pause or cancel (`JobInterruptedException`), and fails with a classified reason and the last error line (`DownloadFailedException`). `StreamingProcess` runs it for real: no shell, UTF-8, stdout and stderr merged, kills the whole process tree on stop. Not yet connected to a job queue or HTTP |
| Jobs | `JobManager` (package `jobs`, no Spring): states `queued`, `running`, `paused`, `completed`, `failed`, `cancelled`; pause, resume, cancel, retry with the same rules as the Python version (a queued job is paused or cancelled by invalidating its pending run); failure reason and fix (`FailureAdvice`); log cap; throttled progress; at most `nextube.jobs.max-concurrent` jobs at once; live events (`snapshot`, then `state`, `progress`, `log`) through `Subscription`. In memory for now |
| Job API | `JobsController`: `POST /api/jobs` (201), `GET /api/jobs`, `GET /api/jobs/{id}`, `POST /api/jobs/{id}/pause\|resume\|cancel\|retry`, `GET /api/jobs/{id}/events` (SSE, a ping comment every 15 s, ends when the job completes, fails or is cancelled). Errors: `job_not_found` (404), `invalid_state` (409), `invalid_options` (400), `invalid_url` (400). `JobsConfig` wires the manager to the real runner; downloads go to `nextube.data-dir` (default `./data`, ignored by git) |
| Tests | 85 JUnit tests (a few skip on Windows, and `DownloadRunnerLiveTest` skips unless `NEXTUBE_LIVE` is set): 22 ported earlier (URLs, inspect mapping, durations, error classification, process runner) plus 19 for download options, formats and arguments, 24 for the progress parser, runner and process streaming, and 19 for jobs and failure advice. The Spring layer of the job API (controller, config, SSE) is compiled but not yet exercised by a test. `mvn test` passes on JDK 21 with Spring Boot 4.1.2, and yt-dlp accepted every flag `DownloadArgs` produces (checked by hand against the real tool with Deno installed) |

## To port from the Python reference

| Feature | Python reference | Notes for the Java port |
|---|---|---|
| Request validation | `schemas.py` | Bean Validation on request records; same option names |
| Already-downloaded flags | archive file read in `inspector.py` | Read from the database once downloads are persisted |

Option names (kept identical so the frontend does not change): `quality`, `audioOnly`, `audioFormat`, `subtitleLangs`, `includeAutoSubs`, `embedChapters`, `embedTags`, `speedLimit`, `retryPasses`, `skipDownloaded`, `selectedIds`, `rangeStart`, `rangeEnd`, `sinceDate`, `includeShorts`, `includeLive`.

## How it maps to the frontend

| Frontend piece | Endpoint | Notes |
|---|---|---|
| Global link field, Download screen preview | `POST /api/inspect` | Send `url`, optional `includeShorts` and `includeLive`. `hasCaptions` is `null` for playlist items, so the TypeScript type should become `boolean \| null`. Size estimates are empty until computed |
| "Add to queue" | `POST /api/jobs` | Not yet in Java (see the table above) |
| Queue screen | `GET /api/jobs`, job actions, `GET /api/jobs/{id}/events` | Not yet in Java. Add `'cancelled'` to the `JobState` type |
| Settings and Dashboard service panels | `GET /api/system/status` | Replaces the fixed tool versions in the mock data |

## Not built yet

1. A Deno check in `/api/system/status`: yt-dlp needs a JavaScript runtime for YouTube, and Docker must install one.
2. Persistence (PostgreSQL, Flyway) and the job table, so jobs survive restarts and workers can scale.
3. Accounts, per-user folders, quotas and the cookies upload.
4. Library endpoints, file listing, signed downloads and ZIP bundles.
5. Transcript, code-extraction (with GitHub links) and conversion jobs, based on the three original tools.
6. Proxy support per job and the YouTube-blocking mitigations from `ARCHITECTURE.md`.
7. A Dockerfile and CI that runs `mvn verify` and the Python-versus-Java parity checks.

## Suggested next steps

Differences from the Python option handling, on purpose: `selectedIds` entries must look like video ids (`A-Z a-z 0-9 _ -`), because they are placed in one `--match-filters` regular expression; `sinceDate` must be a real calendar date; the Python API's `match_filter` callback became the CLI filter `id ~= "^(?:a|b)$"`. The failure reason text with a suggested fix (`errors.py`, `classify_error`) is not ported yet; it belongs with the job states.

1. Run `mvn test` and `mvn spring-boot:run` in `server/`, then call `/api/inspect` with a real playlist. If the build fails on a Spring Boot 4 API difference, the most likely places are listed in `server/README.md`.
2. Port the download options and runner, then the job queue and SSE, using the Python files as the oracle.
3. Connect the frontend: add `src/lib/api.ts` and replace the mock inspect code first.
