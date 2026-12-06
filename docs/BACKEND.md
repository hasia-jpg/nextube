# Nextube: Backend status

Version 0.2 · The backend is Java 21 with Spring Boot, in `server/` (see `server/README.md` to run it). A Python prototype of the download service is kept in `reference/python-server/` as the behavioural reference while features are ported; do not extend it.

## Access model: open to anyone, no accounts

Decision: the app is open to everyone and has no sign-up or login. That works only with these rules, which are built:

- **Anonymous sessions.** Each browser makes a random id (`src/lib/session.ts`), keeps it in localStorage and sends it as the `X-Nextube-Session` header (the live-events call uses a `session` query parameter, because an EventSource cannot set headers). A job belongs to the id that created it. Everyone else gets `404 job_not_found`, the same answer as for a job that does not exist, so ids cannot be probed. The id is the only protection, so it is a random UUID (about 122 random bits). The app does not log it, but the live-events URL contains it, so a proxy's access log may. Clearing site data starts a fresh session and the old jobs can no longer be reached.
- **Limits per visitor and per server.** At most 3 unfinished downloads per session and 100 on the server (`429 limit_reached`), and per address 30 link lookups and 10 new jobs a minute (`429 rate_limited`). They are settings under `nextube.jobs` and `nextube.limits`. A visitor can make endless session ids, so the per-address limit is the one that matters; it needs the real client address, see `trust-forwarded-for` in `DEPLOYMENT.md`.

Still needed before this is safe to run in public (none of it is built):

1. **Clean-up.** Finished jobs stay in memory, and downloaded files stay on disk, until the server restarts. Both need a retention time.
2. **Disk limits.** A cap on how much one session and the whole server may store.
3. **Per-session files.** Downloads are all written to one shared folder. The Library endpoints must serve each session only its own files, through unguessable links.
4. **Limits on what one job can fetch** (video length, playlist size, total bytes), so one job cannot fill the disk.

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
| Job API | Every call needs the session header (see Access model). `JobsController`: `POST /api/jobs` (201), `GET /api/jobs`, `GET /api/jobs/{id}`, `POST /api/jobs/{id}/pause\|resume\|cancel\|retry`, `GET /api/jobs/{id}/events` (SSE, a ping comment every 15 s, ends when the job completes, fails or is cancelled). Errors: `job_not_found` (404), `invalid_state` (409), `invalid_options` (400), `invalid_url` (400). `JobsConfig` wires the manager to the real runner; downloads go to `nextube.data-dir` (default `./data`, ignored by git) |
| Tests | 85 JUnit tests (a few skip on Windows, and `DownloadRunnerLiveTest` skips unless `NEXTUBE_LIVE` is set): 22 ported earlier (URLs, inspect mapping, durations, error classification, process runner) plus 19 for download options, formats and arguments, 24 for the progress parser, runner and process streaming, and 19 for jobs and failure advice. The Spring layer of the job API (controller, config, SSE) is compiled but not yet exercised by a test. `mvn test` passes on JDK 21 with Spring Boot 4.1.2, and yt-dlp accepted every flag `DownloadArgs` produces (checked by hand against the real tool with Deno installed) |

## To port from the Python reference

| Feature | Python reference | Notes for the Java port |
|---|---|---|
| Request validation | `schemas.py` | Bean Validation on request records; same option names |
| Already-downloaded flags | archive file read in `inspector.py` | Read from the database once downloads are persisted |

Option names (kept identical so the frontend does not change): `quality`, `audioOnly`, `audioFormat`, `subtitleLangs`, `includeAutoSubs`, `embedChapters`, `embedTags`, `speedLimit`, `retryPasses`, `skipDownloaded`, `selectedIds`, `rangeStart`, `rangeEnd`, `sinceDate`, `includeShorts`, `includeLive`.

## How it maps to the frontend

The client code is in `src/lib/`: `api.ts` (calls and the SSE stream), `jobs.ts` (job type mapping and live-event handling), `downloadOptions.ts` (Download screen controls to server options).

| Frontend piece | Endpoint | State |
|---|---|---|
| Download screen preview and video table | `POST /api/inspect` | Connected. Looks the link up 500 ms after typing stops; shows the server's error message when it fails |
| "Add to queue" | `POST /api/jobs` | Connected. Sends only the videos ticked in the table, the range, the since date and the options |
| Queue screen | `GET /api/jobs`, `POST /api/jobs/{id}/pause\|resume\|cancel\|retry`, `GET /api/jobs/{id}/events` | Connected. Loads on start-up and when the Queue or Dashboard opens; follows every unfinished job live and closes the stream when the job ends. "Clear" only hides a finished job in the browser (there is no delete endpoint until jobs are stored in PostgreSQL) |
| Settings and Dashboard service panels | `GET /api/system/status` | `getSystemStatus()` exists in `api.ts`; the screens still show the mock tool versions |

Known gaps: the server has no separate "embed cover art" option, so the Download screen's cover toggle and the tags toggle both switch on `embedTags`; the Library, History, Transcripts, Code extractor and Convert screens still use mock data.

## Not built yet

1. A Deno check in `/api/system/status`: yt-dlp needs a JavaScript runtime for YouTube, and Docker must install one.
2. Persistence (PostgreSQL, Flyway) and the job table, so jobs survive restarts. Worth doing together with the clean-up job above.
3. The four open-access items listed under "Access model" (clean-up, disk limits, per-session files, per-job limits) and the cookies upload. Accounts are not planned.
4. Library endpoints, file listing, signed downloads and ZIP bundles.
5. Transcript, code-extraction (with GitHub links) and conversion jobs, based on the three original tools.
6. Proxy support per job and the YouTube-blocking mitigations from `ARCHITECTURE.md`.
7. CI that runs `mvn verify` and the Python-versus-Java parity checks. A Dockerfile exists (`server/Dockerfile`, see `DEPLOYMENT.md`) but has not been built or run yet.

## Suggested next steps

Differences from the Python option handling, on purpose: `selectedIds` entries must look like video ids (`A-Z a-z 0-9 _ -`), because they are placed in one `--match-filters` regular expression; `sinceDate` must be a real calendar date; the Python API's `match_filter` callback became the CLI filter `id ~= "^(?:a|b)$"`. The failure reason text with a suggested fix (`errors.py`, `classify_error`) is not ported yet; it belongs with the job states.

1. Store jobs in PostgreSQL (Flyway), with a delete endpoint, so the queue survives a restart.
2. Connect the Settings and Dashboard service panels to `GET /api/system/status`, and add a Deno check to it.
3. Library endpoints for each session's own files (list, download, ZIP), with per-session folders, then retention clean-up and disk limits.
