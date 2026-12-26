# Nextube: Backend status

> For a guided tour of how the Java code works (classes, threads, locking, security, quirks), read [JAVA_DEEP_DIVE.md](JAVA_DEEP_DIVE.md).

Version 0.2 · The backend is Java 21 with Spring Boot, in `server/` (see `server/README.md` to run it). A Python prototype of the download service is kept in `reference/python-server/` as the behavioural reference while features are ported; do not extend it.

## Decisions

1. **No accounts.** The app is open to everyone; see "Access model" below.
2. **No database.** Jobs live in memory and files on disk, and nothing else is stored. A database would only matter for things this app does not have: accounts, history that outlives a day, or several servers sharing one queue. Finished jobs and their files are deleted after 24 hours anyway, so there is little worth saving. What this costs, knowingly:
   - A restart or deploy loses the queue. Downloads in progress stop, the job list is empty, and the files they wrote are removed by the clean-up (15 minutes after the restart).
   - Only one backend instance can run, because the job list is in that process. There is no queue shared between servers and no separate worker pool.
   - Memory use stays bounded: finished jobs are removed with their files after the retention time, and the per-visitor and server-wide limits cap the rest.
   - If this is ever reconsidered, the place to change is `JobManager`, which is the only code that holds job state.

## Access model: open to anyone, no accounts

Decision: the app is open to everyone and has no sign-up or login. That works only with these rules, which are built:

- **Anonymous sessions.** Each browser makes a random id (`src/lib/session.ts`), keeps it in localStorage and sends it as the `X-Nextube-Session` header (the live-events call uses a `session` query parameter, because an EventSource cannot set headers). A job belongs to the id that created it. Everyone else gets `404 job_not_found`, the same answer as for a job that does not exist, so ids cannot be probed. The id is the only protection, so it is a random UUID (about 122 random bits). The app does not log it, but the live-events URL contains it, so a proxy's access log may. Clearing site data starts a fresh session and the old jobs can no longer be reached.
- **Limits per visitor and per server.** At most 3 unfinished downloads per session and 100 on the server (`429 limit_reached`), and per address 30 link lookups and 10 new jobs a minute (`429 rate_limited`). They are settings under `nextube.jobs` and `nextube.limits`. A visitor can make endless session ids, so the per-address limit is the one that matters; it needs the real client address, see `trust-forwarded-for` in `DEPLOYMENT.md`.

Storage, delivery and clean-up, which make this safe enough to run in public, are built (next section). What is left is listed there too.

## Files: storage, delivery and clean-up

- **One folder per job**, named by a hash of the session id: `<data-dir>/sessions/<sha256(session)[0..32]>/<jobId>/files/...` plus the job's `archive.txt`. The session id is a password, so it never appears in a path or a download link.
- **Getting files out.** `GET /api/jobs/{id}/files` (session header) lists a job's finished files, each with a signed link, plus a link to all of them as a ZIP. `GET /api/files/{token}` serves a link without any header: a browser follows a plain `<a href>`, which cannot send one. A link is an HMAC-signed, 10-minute permission for one file or one job's ZIP; it cannot be altered or extended, and anyone who holds it can use it until it expires. Files are always sent as downloads (`attachment`, `nosniff`), and a path from a link is refused unless it is a plain, visible file inside that job's `files` folder, after following any symlinks. Hidden and partial files (`.part`, `.ytdl`, `.tmp`) are never listed or served. Range requests work for single files; ZIPs are streamed with no temporary file.
- **Deleting.** `DELETE /api/jobs/{id}` removes a finished job and its folder (409 `invalid_state` while it runs; cancel it first). The Queue screen's Delete button uses it.
- **Limits on one job** (`nextube.limits.*`): at most 100 videos (yt-dlp `--max-downloads`; a request that ticks more is refused up front), 1 GiB per file (`--max-filesize`), 4 hours per video with live streams skipped (`--match-filters`, combined with the selection into one condition), and 2 GiB written in total, checked every two seconds while the job runs; a job that passes it is stopped and fails with a clear reason.
- **Disk limits** (`nextube.storage.*`): 3 GiB per visitor and 20 GiB for the server. A new job is refused (`429 limit_reached`) when its visitor's folder or the whole area is full.
- **Clean-up** (`Janitor`, every 10 minutes): finished jobs and their files are deleted 24 hours after they finish; job folders that no job points at (a restart empties the in-memory job list) are deleted once they are 15 minutes old; if the area is still over its cap, the oldest finished jobs are deleted until it is not. Jobs that are queued, running or paused are never touched.

What is still missing or worth knowing:

1. **Jobs are in memory, by design** (see "Decisions"). After a restart the job list is empty, so earlier results can no longer be reached; their files are removed about 15 minutes later by the orphan sweep.
2. **"Skip already downloaded" now works per job.** The archive lives in the job's own folder, so it makes a retry or resume skip finished videos, but a new job for the same playlist downloads everything again.
3. **Disk usage is measured by walking folders** when a job is created and when the clean-up runs. That is fine for a small server; a large one would keep a running total.
4. Results of transcript, code and convert jobs are read from the Queue screen's Files panel. Text-like files (transcripts, subtitles, notes, code, CSV) have a **View** button that shows the first 200 KB inline, read with a range request, with Copy and a search box (case-insensitive, previous/next, Enter and Shift+Enter, up to 1000 highlighted matches). Export is the Download link.
5. The yt-dlp options behind the job limits (`--match-filters "duration <=? N & !is_live"`, `--max-downloads`, `--max-filesize`) were written from the yt-dlp documentation and have not been run against the real tool; see the check in `DEPLOYMENT.md`.

## Cookies (age-restricted and members-only videos)

- **Endpoints**, all with the session header: `PUT /api/cookies` (body is the file's text, `text/plain`, at most 512 KB), `GET /api/cookies` (is a file stored, how many cookies, when it expires; never the content), `DELETE /api/cookies`. Upload is rate-limited like job creation. Error: `400 invalid_cookies`.
- **Cleaned on upload** (`CookieFile`): only valid Netscape lines for `youtube.com` and `google.com` (and their subdomains) are kept; cookies for every other site, malformed lines and control characters are dropped before anything is written. The response says how many were kept and how many lines were left out. Error messages never contain any of the file.
- **Stored** (`CookieStore`) at `<data-dir>/cookies/<hash of session>.txt`, outside the job folders (so the clean-up and the disk count never touch it), owner-only permissions where the system has them, and **expires after `nextube.cookies.ttl-hours` (24)**. An expired file is deleted when it is next looked at and by a sweep every 10 minutes. A restart does not lose it; the 24-hour limit still applies.
- **Used by jobs:** when a run starts, the session's cookies (if any) are copied to `<job folder>/cookies.txt` and passed to yt-dlp with `--cookies`; the copy is deleted when the run ends, success or not, because yt-dlp rewrites the file it is given. The job log says "Using your uploaded cookies". A job that is already running does not pick up a new upload; retry or resume it. Inspect (the link preview) does not use cookies yet.
- **Not verified against the real service:** the Java and the validator are tested, but nobody has yet downloaded an age-restricted video with a real cookie file. See the check in `DEPLOYMENT.md`. Also note that YouTube may sign out or flag an account whose cookies are used from a data-centre address; this is why the UI recommends a secondary account.

## Transcripts (tried against real YouTube)

Package `dev.nextube.transcripts`, no Spring and no processes, so it is fully unit tested:

- `SubtitleParser`: reads yt-dlp's WebVTT and SRT into cues. YouTube's automatic captions repeat every line two or three times (rolling cues); when a file has the inline word-timing tags, a line that was already on screen is dropped, so each line is kept once at the time it first appeared. Written captions are left alone, so a genuinely repeated line survives. Also decodes entities, strips tags, sorts, and fixes overlapping or empty cue times.
- `LanguageChooser`: picks the caption track from the priority list. Written captions in any priority language beat automatic ones; automatic captions count only in the original language (the `-orig` track, or the video's own language), because yt-dlp also lists machine translations into every language. "Any language" falls back to the video's own language, then the first written one, then the original automatic one.
- `TranscriptRenderer`: TXT, MD, JSON, SRT and VTT, plus one combined markdown file for a playlist. With timestamps on, MD links each time to the video at that second. Caption text is escaped so it cannot become headings, links or HTML, and VTT text cannot contain markup.
- `TranscriptIndex`: the `index.csv` (one row per video with its status); cells that start with `= + - @` are defused so a hostile video title cannot run as a spreadsheet formula.
- `TranscriptStatus`: the Python tool's status codes (`ok`, `cached`, `disabled`, `no_transcript`, `unavailable`, `age_restricted`, `blocked`, `skipped`, `error`).

- `TranscriptRunner`: the orchestration, with no Spring. For each video it runs `yt-dlp --dump-json` (the caption lists), chooses a track, then `yt-dlp --write-subs` or `--write-auto-subs --sub-langs <key> --sub-format vtt/best --convert-subs vtt` into a work folder, parses it, and writes one file per chosen format as `NN - Title.ext` into `<job>/files`, plus a combined markdown file and `index.csv`. Between videos it waits (`delayMillis`, at least 250 ms, at most 10 s). A temporary failure (`blocked`, `timeout`, `error`) is retried up to `retries` times (at most 5) with pauses of 2x, 4x, 8x the delay (capped at 30 s); private, unavailable, age-restricted and members-only videos are not retried. **When a video is still blocked after its retries, that video is `blocked`, every later one is `skipped`, and no more requests are sent.** If nothing at all was made because of a block, the job fails with `blocked`; if some transcripts were made, the job completes and the index shows the rest. yt-dlp reports a refused subtitle request as a warning with exit code 0; that is recognised as a block too. Raw captions are cached in `<job>/captions`, so retrying the same job reports `cached` for finished videos and makes no request for them.
- `TranscriptOptions`: formats, languages (validated codes, at most 10), any-language, timestamps, combine, delay and retries, with the server's floor and caps applied.
- `VideoInfo`: reads yt-dlp's JSON (already parsed to a map, with Spring's `JsonParserFactory` in the real wiring) for the id, title, language and caption keys; a language with an empty format list does not count.
- Safety: video ids must be 11 characters of `[A-Za-z0-9_-]`, caption keys must not look like options (so a key like `--exec` is never passed on), and yt-dlp receives the URL after `--`.
- `disabled` is never produced: yt-dlp does not say whether the owner turned captions off, so such a video shows as `no_transcript`.

- **As a job:** `POST /api/jobs` with `"type": "transcript"`, `url` (the playlist, channel or video link, used for the title), `videoIds` (1 to 500 ids, repeats dropped, each 11 characters of `[A-Za-z0-9_-]`; also limited by `nextube.download.max-items` when that is set), optional `videoTitles` in the same order, and optional `transcript` settings `{formats, languages, anyLanguage, timestamps, combine, delayMillis, retries}`. It uses the same queue, limits, cookies copy, pause, resume, cancel, retry, live events, files, ZIP and clean-up as a download. `DownloadJob` and `NewJob` carry an optional transcript spec; `JobsConfig` runs `TranscriptRunner` when it is set. The job's `formatLabel` reads like `Transcript · MD/SRT`.
- **When it ends:** at least one transcript made means the job completes (the `index.csv` lists the rest); none made means it fails. A block fails it with the rate-limit advice. Any other outcome fails with "No transcripts could be made: 2 no transcript, 1 unavailable." and advice that points at `index.csv`.
- **Repository ZIPs (FR-26):** with `code.downloadRepos` (off by default), the linked public repositories are saved to `files/repos/owner__repo.zip`, each once per job. Only `https://github.com/owner/repo` links are accepted and the address is built from those two validated names (`codeload.github.com`), redirects are not followed, at most 10 repositories per job, 50 MB each and 200 MB in total. Anything that cannot be saved is listed in `repos/not_downloaded.txt` and never fails the job. No GitHub token is used, so private repositories show as not found.
- **Viewer (FR-19):** view, search, copy and export (download) are done. The operator proxy (`NEXTUBE_PROXY`) is done and applies to every yt-dlp call; resume continues from the start of the job but finished videos are `cached`.
- **Not tried with real YouTube.** The parser, language choice and runner have only met scripted yt-dlp output and hand-written samples. Run a real job (check 7 in `DEPLOYMENT.md`) before trusting rolling-caption handling.

## Access code (optional)

`AccessCode` (api package; constant-time comparison of SHA-256 hashes, and the per-address lockout for wrong codes), `AccessGate`, `AccessGateConfig` (a handler interceptor on `/api/**`) and `AccessController` (`GET /api/access` returns `{required, granted}`). When `nextube.access-code` is set, every API call needs the code in `X-Nextube-Access`; exempt: `OPTIONS`, `/api/access`, `/api/files/**` (signed links) and anything outside `/api` (the actuator). The event stream (`/api/jobs/<id>/events`) also accepts `?access=` because an `EventSource` cannot set headers. A refused call is `401 access_required` in the usual error shape (`AccessGate` is a handler interceptor, not a servlet filter, so CORS headers are on the answer and the normal error handler writes it). A *wrong* code (not a missing one) counts against the sender's address; past `access-failures-per-minute` the answer is `429 rate_limited`. The frontend keeps the code in `localStorage` (`access.ts`), sends it on every call, and shows `AccessGate` when the server says a code is needed or refuses the saved one.

## Convert (tried with a real MP3 to M4A)

Package `dev.nextube.convert`.

- **What it does:** converts files of one of the person's own *finished* jobs to MP3, M4A, MP4 or WebM with ffmpeg, into the new job's `files` folder.
- **A file from the person's own computer (FR-31, `UploadController`):** `POST /api/uploads?name=Lesson.mp4` with the file as the raw body. It is written straight to disk as the only file of a new *finished* job (source type `Upload`), so choosing, converting, downloading, expiry and deleting work as for any other job. Refused: a name that does not end like an audio or video file, an empty file, one larger than `NEXTUBE_MAX_FILE_SIZE_BYTES`, and one that does not fit in the visitor's space or on the disk (checked before and during the upload). A half-sent file is deleted.
- **As a job:** `POST /api/jobs` with `"type": "convert"`, `sourceJobId`, `files` (relative paths from that job's file list, at most 50), and optional `convert` settings `{format, audioKbps, videoQuality}`. The controller refuses a job that is not the caller's (answered like a missing job), is not completed, or a file that is not an audio or video file, and resolves every path with `JobStorage.resolveFile`, the same check the download links use, so a path can never leave that job's folder. The result is named like the source (`Lecture 1.mp3`, then `Lecture 1 (2).mp3` if taken). Job label reads like `Convert · MP3 192k`. **Retry:** each finished file is noted in `convert-done.txt` in the job folder (outside `files/`, so it is never offered as a download), keyed by position, source file and settings. A retried job skips files already converted instead of making `name (2).mp3` copies; changed settings, a deleted result or an unreadable note mean the file is converted again.
- **ffmpeg arguments** (`FfmpegArgs`): `-nostdin -y -progress pipe:1`, subtitles and data streams dropped. MP3 `libmp3lame`, M4A `aac` (+faststart), both with `-vn`; MP4 `libx264` (CRF 20 / 23 / 28 for high / balanced / compact), `yuv420p`, `aac`; WebM `libvpx-vp9` (CRF 28 / 33 / 38, row-mt), `libopus`. Audio bitrate options: 96, 128, 160, 192, 256, 320 kbps (anything else is snapped to the nearest). Paths follow `-i` and the end of the options, so a file name can never be read as an option. An uploaded file could be a disguised playlist that makes ffmpeg read other files or addresses, so ffmpeg may only open the file itself (`-protocol_whitelist file`) and only real media formats (`-format_whitelist`).
- **Progress** (`FfmpegProgress`): the input's `Duration:` line, then `out_time_us=` lines, per file and overall; the speed is ffmpeg's own figure.
- **Failures:** a file that cannot be converted (no sound to extract, damaged, already expired) is reported in the job log and the rest carry on; the partial output is deleted. A job that converted nothing fails with "Nothing could be converted: ..." and advice. Cancelling removes the unfinished file.
- **Cost:** VP9 encoding is slow and uses a lot of CPU; the number of jobs running at once (`nextube.jobs.max-concurrent`) is the only limit. Output size is not capped beyond the visitor's disk quota, which is checked when the job is created.
- **Not built:** a size estimate beyond "about N MB per minute of sound", and a video resolution or crop option.

## Transcript search

`GET /api/transcripts/search?q=` (package `transcripts`, `TranscriptSearch`) looks for a phrase of 2 to 100 characters in every transcript of the caller's own jobs. It reads the captions each transcript job keeps in its `captions` folder, so it does not depend on the output formats chosen. Case is ignored, spaces match any run of spaces, and a phrase that runs over two caption lines is found. The answer has, per video, the total and the first 5 matches with their time and some context. A video in several jobs is searched once; at most 500 videos are read, newest jobs first (`truncated` says when there were more). Limit: 30 searches per address per minute.

## Code extractor (runs against real YouTube)

Package `dev.nextube.code`. It is an independent implementation from the spec (the Python tool's source is not in this repository), so it is not guaranteed to match that tool's output line for line.

- `LineScorer` and `CodeFinder`: score each line as code, prose, blank or neutral from simple signs (a trailing `;` or brace, a language keyword at the start, a link, a timestamp, a long sentence). Consecutive code lines form a block; comments and a couple of blank lines (more while a brace is open) stay inside it, a line of ordinary writing ends it. The block is cut from its first to its last code line, so the sentence before it and "subscribe!" after it are left out. The biggest block wins.
- Languages: Java, Python, JavaScript and C++, detected per block by counting each language's own signs, or fixed by the person.
- `JavaWrapper`: code that declares a type is left alone and the public type names the file (`Account.java`); loose methods get a `Main` class; loose statements get a `Main` class with a `main` method; imports are hoisted. Can be switched off. Code with several `public` classes becomes one file per class, because Java does not compile them from one file; when it cannot be cut safely (a missing brace, the same class twice, two packages) it stays one file.
- `GitHubLinks`: repository links (`github.com/owner/repo`, with or without `https://`), each once; GitHub's own pages and owner-only links are ignored; `.git` and trailing punctuation are removed.
- `CodeExtractor`: looks in the description, then the pinned comment, then the uploader's own comments; the first place with a block of at least `minCodeLines` lines wins. With no code, the description is kept as a fallback.
- `CodeRunner`: one `yt-dlp --dump-json` call per video, with `--write-comments --extractor-args youtube:max_comments=50,all,0,0;comment_sort=top` when comments are searched (comments are slower and add risk of a block, so they can be switched off). Same pacing, retries, block handling and cancel behaviour as the transcript runner. Writes `files/NN_Title/<code file or files>` (or `description.txt`), `github_links.txt` when links were found, and `files/index.csv` (statuses `code_found`, `description_only`, `nothing_found`, `unavailable`, `age_restricted`, `blocked`, `skipped`, `error`). A job that saved nothing fails with "Nothing could be saved: ..." and advice pointing at `index.csv`.
- **As a job:** `POST /api/jobs` with `"type": "code"`, `url`, `videoIds` (up to 200), optional `videoTitles`, and optional `code` settings `{language, wrapInClass, searchComments, minCodeLines, delayMillis, retries, downloadRepos, readScreen}`. The job's `formatLabel` reads `Code · auto` or `Code · Java`.
- **Code shown on screen (FR-28, Beta, `readScreen`, off by default):** only for a video whose text has no code, at most 10 videos in a job. `CodeRunner` downloads the picture (up to 1080p, no sound, within the file size and length limits). `ScreenReader` lets ffmpeg take a picture every 5 seconds (at most 240 pictures, so less often in a video over 20 minutes; pictures that did not change are skipped) and Tesseract read each one. `ScreenText` rebuilds the indentation from where each word stood and removes line numbers; when an editor has a sidebar, the picture is read again without it. `CodeFinder` picks out the code, and views whose lines were already seen are dropped. The result is `on_screen_code.txt`, with a warning and a link to the moment in the video for each part; `index.csv` says `On screen (Beta)`. The video and pictures are deleted. If the picture cannot be read, the description is still saved and `index.csv` says why. Tried on two made-up editor windows (one perfect, one with a single wrong character in 22 lines) and on 5 minutes of a real notebook recording (about 45 seconds of work), and on two real YouTube lessons of 10 minutes each in the Docker image (just over 5 minutes together, download included). The code was usable, with misread letters, stray marks and repeated parts. Small, blurred or handwritten code will not work.
- **Not built:** shell commands and other languages are not recognised; the heuristic was tried on hand-written samples and on the real text of nine programming videos (4 had Java or Python code, 5 had none; all nine came out right). JavaScript and C++ were only tried on samples.

## Built so far (Java)

| Area | State |
|---|---|
| URL detection | Video, playlist, channel (@handle, /channel, /c, /user), Shorts, live, embed, youtu.be; a video link with a playlist becomes the playlist; auto-generated mix lists (RD...) are treated as single videos; every non-YouTube host, user-info and custom port is rejected |
| Inspect | `POST /api/inspect` previews a video, playlist or channel (optional Shorts and live tabs) with the same JSON as the frontend's `PlaylistVideoItem`; deduplicates across tabs, caps at 500 items and sets `truncated` |
| Errors | yt-dlp failures become a code, HTTP status and plain-language message (private, unavailable, age_restricted, members_only, blocked, timeout, tool_missing, no_videos, invalid_url) in one response shape: `{"code", "message"}` |
| Tool status | `GET /api/system/status` reports whether yt-dlp, ffmpeg, Deno and Tesseract can run, with versions (`denoReady`, `denoVersion`, `tesseractReady`, `tesseractVersion`; the paths are `nextube.deno.path` and `nextube.tesseract.path`), and the largest upload (`maxUploadBytes`) |
| External processes | `ProcessRunner`: no shell, arguments as a list, concurrent stream draining, timeout with kill |
| Download options | `DownloadOptions` (record, same option names, defaults and validation as the Python schemas; bad values give `invalid_options`, HTTP 400), `DownloadFormats` (quality selectors, speed limit, job label), `DownloadArgs` (options to yt-dlp command-line arguments, no shell). Pure Java in `core` |
| Formatting | Sizes, speeds, ETAs and `safeName` (folder names that cannot escape the library) added to `Formatting` |
| Download runner | `DownloadRunner` (package `download`, no Spring): builds the yt-dlp command from `DownloadArgs`, runs retry passes, turns `--progress-template` lines (`ProgressLine`) into throttled progress reports, stops on pause or cancel (`JobInterruptedException`), and fails with a classified reason and the last error line (`DownloadFailedException`). `StreamingProcess` runs it for real: no shell, UTF-8, stdout and stderr merged, kills the whole process tree on stop. |
| Jobs | `JobManager` (package `jobs`, no Spring): states `queued`, `running`, `paused`, `completed`, `failed`, `cancelled`; pause, resume, cancel, retry with the same rules as the Python version (a queued job is paused or cancelled by invalidating its pending run); failure reason and fix (`FailureAdvice`); log cap; throttled progress; at most `nextube.jobs.max-concurrent` jobs at once; live events (`snapshot`, then `state`, `progress`, `log`) through `Subscription`. In memory for now |
| Job API | Every call needs the session header (see Access model). `JobsController`: `POST /api/jobs` (201), `GET /api/jobs`, `GET /api/jobs/{id}`, `POST /api/jobs/{id}/pause\|resume\|cancel\|retry`, `GET /api/jobs/{id}/events` (SSE, a ping comment every 15 s, ends when the job completes, fails or is cancelled). Errors: `job_not_found` (404), `invalid_state` (409), `invalid_options` (400), `invalid_url` (400). `JobsConfig` wires the manager to the real runner; downloads go to `nextube.data-dir` (default `./data`, ignored by git) |
| Storage and delivery | `JobStorage`, `DownloadLinks`, `ZipStreamer`, `ContentDispositions`, `StorageQuota` (package `storage`) and `FilesController`: per-job folders, safe path resolution, signed links, ZIP, quotas |
| Cookies | `CookieFile` (core, pure), `CookieStore` (storage), `CookiesController` (api); wiring in `JobsConfig` and `StorageConfig` |
| Clean-up | `Janitor` (package `jobs`) with the retention, orphan and disk-cap rules above; `JobManager.delete`, `removeFinishedBefore`, `removeOldestFinished` |
| Tests | 339 JUnit tests with `mvn verify`; 5 skip themselves without a Unix system or `NEXTUBE_LIVE`. File delivery and transcript search are also tested through the web layer |

## To port from the Python reference

| Feature | Python reference | Notes for the Java port |
|---|---|---|
| Request validation | `schemas.py` | Bean Validation on request records; same option names |
| Already-downloaded flags | archive file read in `inspector.py` | Dropped: each job has its own archive now, so there is no global record for inspect to read |

Option names (kept identical so the frontend does not change): `quality`, `audioOnly`, `audioFormat`, `subtitleLangs`, `includeAutoSubs`, `embedChapters`, `embedTags`, `embedCover` (new here: cover art on its own; follows `embedTags` when not sent), `speedLimit`, `retryPasses`, `skipDownloaded`, `selectedIds`, `rangeStart`, `rangeEnd`, `sinceDate`, `includeShorts`, `includeLive`.

## How it maps to the frontend

The client code is in `src/lib/`: `api.ts` (calls and the SSE stream), `jobs.ts` (job type mapping and live-event handling), `downloadOptions.ts` (Download screen controls to server options).

| Frontend piece | Endpoint | State |
|---|---|---|
| Download screen preview and video table | `POST /api/inspect` | Connected. Looks the link up 500 ms after typing stops; shows the server's error message when it fails |
| Transcripts: "Add to queue" | `POST /api/inspect`, `POST /api/jobs` with `type: transcript` | Connected. Choose videos, languages (priority order), formats, timestamps, combined file, delay and retries |
| "Add to queue" | `POST /api/jobs` | Connected. Sends only the videos ticked in the table, the range, the since date and the options |
| Queue screen | `GET /api/jobs`, `POST /api/jobs/{id}/pause\|resume\|cancel\|retry`, `GET /api/jobs/{id}/events` | Connected. Loads on start-up and when the Queue or Dashboard opens; follows every unfinished job live and closes the stream when the job ends. Delete removes a finished job and its files (`DELETE /api/jobs/{id}`); "Clear" only hides one in the browser |
| Settings and Dashboard service panels | `GET /api/system/status` | Connected through `useSystemStatus()`; shows yt-dlp, ffmpeg and Deno, or "unreachable" |

Transcripts and Code Extractor: connected (create a job, read results from the Queue's files). Settings cookies: connected (`getCookiesStatus`, `uploadCookies`, `deleteCookies`).

## Not built yet

1. Better reading of code on screen (FR-28 is a Beta: it repeats parts and misreads some letters).
2. ~~Proxy support and the YouTube-blocking mitigations~~ Done as an operator setting (`NEXTUBE_PROXY`), cookies for the link preview, and 3 to 8 second pauses between playlist videos. A per-visitor proxy is deliberately not offered.
3. Python-versus-Java parity checks in CI (`mvn verify` already runs there). The Dockerfile (`server/Dockerfile`, see `DEPLOYMENT.md`) builds and passes the container smoke test.

## Suggested next steps

Differences from the Python option handling, on purpose: `selectedIds` entries must look like video ids (`A-Z a-z 0-9 _ -`), because they are placed in one `--match-filters` regular expression; `sinceDate` must be a real calendar date; the Python API's `match_filter` callback became the CLI filter `id ~= "^(?:a|b)$"`. The failure reason text with a suggested fix (`errors.py`, `classify_error`) is not ported yet; it belongs with the job states.

1. Run the yt-dlp job-limit options against the real tool (see the check in `DEPLOYMENT.md`).
3. (Done) Library and History screens were retired; the Queue's Files panel is where results come from.
