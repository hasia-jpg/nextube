# Nextube: Product Requirements Document

> **Revised December 7, 2026.** Two decisions changed the original plan: there are **no accounts** (anyone can use the site; each browser is an anonymous session) and **no database** (jobs live in memory, files on disk for 24 hours). Requirements that depended on accounts, a library, history or storage quotas are marked *Retired* below. See `BACKEND.md` ("Decisions") for the reasons and costs.

Version 0.2 · December 7, 2026

## 1. Summary

Nextube is a dark, developer-focused website where learners paste a YouTube link and get videos, subtitles, transcripts and extracted code in one organised place. It brings the behaviour of three existing command-line tools into a single web product with a Java (Spring Boot) backend, a job queue with live progress, and a unified dashboard. There is no sign-up; files are kept for 24 hours so the visitor can download them. The frontend is designed in Figma; see [ARCHITECTURE.md](ARCHITECTURE.md) for how it is built and [ROADMAP.md](ROADMAP.md) for delivery.

## 2. Problem and goals

Learners following long programming courses, such as a 100-video playlist on a channel like Bro Code, juggle several tools: one to download, another for captions, another to copy code out of descriptions. Each tool is a command line with its own flags, folder layout and failure modes.

**Goals**

- One place to paste a link and receive video, subtitles, transcript and code, organised in one folder per playlist or channel inside the ZIP.
- Reliable bulk jobs: resume, retry, skip what is already downloaded, and give plain-language failure reasons.
- Files that stay available for 24 hours after a job finishes, downloadable one by one or as a single ZIP, with no account.
- A friendly UI for people who do not use a terminal, with the CLIs' power options still available.

**Non-goals for v1**

- Native mobile apps, browser extension, video editing, live-stream recording, public sharing of downloaded media, DRM-protected content, and platforms other than YouTube.

## 3. Users

- **Primary:** self-taught learners and students following video courses who want offline videos, searchable notes and the course code.
- **Secondary:** developers building study material, and teachers curating lessons.

**Jobs to be done**

- Get every video in a course playlist, in the quality I choose, with subtitles.
- Read and search what was said in a video without watching it again.
- Get the code shown in the lessons as ready-to-run files.
- Turn videos into audio for listening on the go.

## 4. Product principles

- **Keep the proven behaviour.** The CLIs encode many YouTube edge cases. Port their behaviour, option names, output layout and tests to the Java backend, and keep yt-dlp and ffmpeg as the engines.
- **Everything is a job.** Every action is a queued job with state, progress, logs and a clear failure reason.
- **Friendly by default, powerful on demand.** Sensible defaults; workers, delays, proxies and retry passes live under Advanced.
- **Honest errors.** Map technical failures to plain language and a suggested fix (captions disabled, blocked by YouTube, yt-dlp needs an update).

## 5. Functional requirements

Priority: **P0** = launch, **P1** = soon after launch, **P2** = later.

### 5.1 Link intake

| ID | Requirement | Priority |
|---|---|---|
| FR-1 | Detect video, playlist, channel (@handle, /channel/UC, /c/) and plain video ID from one input | P0 |
| FR-2 | Preview without downloading: title, channel, thumbnail, item count, durations | P0 |
| FR-3 | Friendly validation errors for private, removed, age-restricted and members-only videos | P0 |
| FR-4 | Paste several URLs at once (batch) | P1 (done) |

### 5.2 Downloads

| ID | Requirement | Priority |
|---|---|---|
| FR-5 | Quality: best, 1080p, 720p, 480p, 360p | P0 |
| FR-6 | Audio-only MP3 or M4A, stored separately from video | P0 |
| FR-7 | Subtitles as .srt in one or more languages, real captions first, auto-generated as fallback | P0 |
| FR-8 | Select individual videos, a range (start and end) and a since-date for channels | P0 |
| FR-9 | Channel tabs: videos by default, optional Shorts and live streams | P0 |
| FR-10 | Resume interrupted downloads, skip finished videos, automatic retry passes (default 3) | P0 |
| FR-11 | Embed cover art, chapters and tags | P1 |
| FR-12 | Speed limit per job | P1 |
| FR-13 | Automatic repair of videos left as separate audio and video files | P1 |
| FR-14 | Output naming: Source Name/001 - Title [videoId].mp4, matching the CLI | P0 |

### 5.3 Transcripts

| ID | Requirement | Priority |
|---|---|---|
| FR-15 | Formats: TXT, MD, JSON, SRT, VTT, any combination | P0 |
| FR-16 | Language priority list with an any-language fallback | P0 |
| FR-17 | Optional timestamps; one combined markdown file per channel or playlist | P0 |
| FR-18 | Per-video status badges: ok, cached, captions disabled, no transcript, unavailable, age restricted, blocked, error | P0 |
| FR-19 | In-app viewer with search, copy, and export | P0 |
| FR-20 | Full-text search across all of a user's transcripts | P1 (done) |
| FR-21 | Advanced settings: workers, delay, retries, proxy (limits enforced by the server) | P1 |

### 5.4 Code Extractor

| ID | Requirement | Priority |
|---|---|---|
| FR-22 | Extract code from the description, then the pinned comment, then uploader comments, and record which source supplied it | P0 |
| FR-23 | Playlist range, wrap-in-class toggle, search-comments toggle, save-description fallback | P0 |
| FR-24 | Editor-style preview, per-file download, and a ZIP of all files (01_title/Main.java layout) | P0 |
| FR-25 | Collect GitHub links found in descriptions and pinned comments and list them per video | P0 |
| FR-26 | Download linked public GitHub repositories as ZIP files (size cap, public only) | P1 |
| FR-27 | Language profiles: Java first, then Python, JavaScript and C++, plus auto-detect | P1 |
| FR-28 | Beta: find code shown on screen using pictures of the video and OCR (Tesseract), with an accuracy warning | P2 (done, Beta) |

### 5.5 Convert

| ID | Requirement | Priority |
|---|---|---|
| FR-29 | Convert a finished job's video to MP3 or M4A | P0 |
| FR-30 | Convert to MP4 or WebM, bitrate options and size estimate | P1 |
| FR-31 | Convert an uploaded local file | P2 (done) |

### 5.6 Queue and files

| ID | Requirement | Priority |
|---|---|---|
| FR-32 | *Retired.* Library with folders, grid and list views, search. Replaced by the Files panel of each finished job (per-file links and one ZIP, kept 24 hours) | Done |
| FR-33 | *Retired.* Storage meter and quota display. Replaced by fixed per-visitor and per-server disk limits, with a clear error when one is reached | Done |
| FR-34 | Queue with states (queued, running, paused, completed, failed), progress, speed, ETA, pause, resume, cancel, retry, delete, and a log console | P0 (done) |
| FR-35 | *Retired.* History table. The Queue lists the session's jobs from the last 24 hours; after that they are gone | Done |
| FR-36 | Browser notification when a long job finishes. Email notification is retired (no accounts) | P1 (done) |
| FR-37 | *Retired.* Tags and collections | Done |

### 5.7 Settings and cookies

| ID | Requirement | Priority |
|---|---|---|
| FR-38 | *Retired.* Sign-up and sign-in. Replaced by anonymous browser sessions: a job is visible only to the browser that created it | Done |
| FR-39 | Defaults for quality, subtitle languages, audio format and transcript formats, kept in the browser | P0 |
| FR-40 | Cookies: upload a cookies.txt for age-restricted or members-only content; delete at any time; clear privacy note | P0 |
| FR-41 | Tools status panel: yt-dlp, ffmpeg and Deno versions and readiness (done). Updating yt-dlp is an operator task, not a user button | P1 |

## 6. Non-functional requirements

| Area | Requirement |
|---|---|
| Performance | Inspecting a link returns in under 5 seconds for a typical playlist; progress updates reach the UI within 2 seconds; tables stay responsive with 500 items (virtualised) |
| Reliability | A failed download is retried in passes and can be resumed; archive logic skips videos already finished in the same job. A server restart loses the queue and running downloads (accepted: no database) |
| Scalability | One backend instance. A limited number of jobs run at once, and per-visitor and server-wide limits stop one visitor from using everything |
| Security and privacy | Cookies never logged and deleted with their job; files private to the browser session that made them; signed download links that expire after 10 minutes; only YouTube (and later GitHub) URLs accepted; files deleted 24 hours after a job finishes |
| Accessibility | WCAG 2.1 AA: keyboard navigation, visible focus, contrast in dark and light themes, status never conveyed by colour alone |
| Compatibility | Latest two versions of Chrome, Edge, Firefox and Safari; responsive at 1440, 834 and 390 px |
| Observability | Structured logs per job and a count of failure reasons; a smoke test that shows when a yt-dlp update breaks extraction |
| Maintainability | Weekly automated test run against the newest yt-dlp; version pinning with controlled upgrades |

## 7. Experience summary

Dark by default with a light theme toggle, developer-focused with a code-editor feel. The delivered design uses a warm "Lamplit Library" palette: espresso backgrounds, parchment text, an amber accent and a soft teal secondary. Manrope is used for UI, Space Grotesk for headings and JetBrains Mono for code, timestamps and logs. Navigation is a left sidebar (Dashboard, Download, Transcripts, Code Extractor, Convert, Queue, Settings) that becomes a bottom bar on mobile. A global top-bar field accepts any YouTube link and routes it to the right module. Details and tokens are in [FRONTEND.md](FRONTEND.md); the original design brief is in [FIGMA_PROMPT.md](FIGMA_PROMPT.md).

## 8. Success metrics

- 90% of playlist jobs complete without manual retry.
- Median time from pasting a link to starting the first download is under 10 seconds.
- At least 70% of videos in code-focused playlists produce an extracted code file.
- Fewer than 5% of jobs fail with an unexplained error.
- Items downloaded per visitor session (there are no user accounts to count).

## 9. Open questions

- Who pays for hosting and bandwidth, and is the site truly public or limited to a closed group? An open site invites abuse; the limits in `BACKEND.md` are the only defence.
- Legal exposure of an open YouTube downloader (YouTube's terms, copyright). This needs legal advice before a public launch.
- Which code languages matter most after Java?
- Should GitHub repo downloads be limited by size, or to the repos linked by the channel owner only?
- Hosting region and budget (this determines the egress IP and proxy strategy).
- Is 24 hours the right retention, or should it be configurable per job?
