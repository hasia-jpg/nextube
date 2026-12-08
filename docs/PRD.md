# Nextube: Product Requirements Document

> **Note (December 2026):** parts of this document describe an earlier plan that included user accounts, a PostgreSQL job table, separate worker pools, Redis and object storage. The project has since decided to have **no accounts** and **no database**: jobs live in memory, files on local disk for 24 hours, and visitors are anonymous browser sessions. Where this document disagrees, `BACKEND.md` ("Decisions") and `DEPLOYMENT.md` are current.

Version 0.1 (draft) · November 17, 2026

## 1. Summary

Nextube is a dark, developer-focused website where learners paste a YouTube link and get videos, subtitles, transcripts and extracted code in one organised place. It brings the behaviour of three existing command-line tools into a single web product with a Java (Spring Boot) backend, a job queue, a personal library and a unified dashboard. The frontend is designed in Figma; see [ARCHITECTURE.md](ARCHITECTURE.md) for how it is built and [ROADMAP.md](ROADMAP.md) for delivery.

## 2. Problem and goals

Learners following long programming courses, such as a 100-video playlist on a channel like Bro Code, juggle several tools: one to download, another for captions, another to copy code out of descriptions. Each tool is a command line with its own flags, folder layout and failure modes.

**Goals**

- One place to paste a link and receive video, subtitles, transcript and code, organised in one folder per playlist or channel.
- Reliable bulk jobs: resume, retry, skip what is already downloaded, and give plain-language failure reasons.
- A library that is searchable, convertible and re-downloadable.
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
| FR-4 | Paste several URLs at once (batch) | P1 |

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
| FR-20 | Full-text search across all of a user's transcripts | P1 |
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
| FR-28 | Beta: find code shown on screen using Watch Skill frames and OCR, with an accuracy warning | P2 |

### 5.5 Convert

| ID | Requirement | Priority |
|---|---|---|
| FR-29 | Convert library videos to MP3 or M4A | P0 |
| FR-30 | Convert to MP4 or WebM, bitrate options and size estimate | P1 |
| FR-31 | Convert an uploaded local file | P2 |

### 5.6 Library, queue, history

| ID | Requirement | Priority |
|---|---|---|
| FR-32 | Library with a folder per playlist or channel, grid and list views, type chips (Video, Audio, Subtitles, Transcript, Code), search by title, detail drawer, delete and re-download | P0 |
| FR-33 | Storage meter and quota display | P0 |
| FR-34 | Queue with states (queued, running, paused, completed, failed), progress, speed, ETA, pause, resume, cancel, retry, and a log console | P0 |
| FR-35 | History table with filters and re-run | P0 |
| FR-36 | In-app and email notification when a long job finishes | P1 |
| FR-37 | Tags and collections | P2 |

### 5.7 Accounts, settings, cookies

| ID | Requirement | Priority |
|---|---|---|
| FR-38 | Email sign-up and sign-in (P0); OAuth with Google and GitHub (P1) | P0 / P1 |
| FR-39 | Defaults for quality, subtitle languages, audio format and transcript formats | P0 |
| FR-40 | Cookies: upload a cookies.txt for age-restricted or members-only content; delete at any time; clear privacy note | P0 |
| FR-41 | Tools status panel: yt-dlp version with update button (admin), ffmpeg status | P1 |

## 6. Non-functional requirements

| Area | Requirement |
|---|---|
| Performance | Inspecting a link returns in under 5 seconds for a typical playlist; progress updates reach the UI within 2 seconds; tables stay responsive with 500 items (virtualised) |
| Reliability | A worker crash never loses a job; state is persisted and jobs resume; archive logic prevents duplicate downloads; retries use exponential backoff |
| Scalability | Workers scale horizontally; media and light jobs run in separate pools so a large channel never blocks a transcript request |
| Security and privacy | Cookies encrypted at rest and never logged; files private per user; signed, expiring download links; only YouTube and GitHub URLs accepted |
| Accessibility | WCAG 2.1 AA: keyboard navigation, visible focus, contrast in dark and light themes, status never conveyed by colour alone |
| Compatibility | Latest two versions of Chrome, Edge, Firefox and Safari; responsive at 1440, 834 and 390 px |
| Observability | Structured logs per job, metrics for failure reasons, alerts when a yt-dlp update breaks extraction |
| Maintainability | Weekly automated test run against the newest yt-dlp; version pinning with controlled upgrades |

## 7. Experience summary

Dark by default with a light theme toggle, developer-focused with a code-editor feel. The delivered design uses a warm "Lamplit Library" palette: espresso backgrounds, parchment text, an amber accent and a soft teal secondary. Manrope is used for UI, Space Grotesk for headings and JetBrains Mono for code, timestamps and logs. Navigation is a left sidebar (Dashboard, Download, Transcripts, Code Extractor, Convert, Library, Queue, History, Settings) that becomes a bottom bar on mobile. A global top-bar field accepts any YouTube link and routes it to the right module. Details and tokens are in [FRONTEND.md](FRONTEND.md); the original design brief is in [FIGMA_PROMPT.md](FIGMA_PROMPT.md).

## 8. Success metrics

- 90% of playlist jobs complete without manual retry.
- Median time from pasting a link to starting the first download is under 10 seconds.
- At least 70% of videos in code-focused playlists produce an extracted code file.
- Fewer than 5% of jobs fail with an unexplained error.
- Weekly active users and items downloaded per active user.

## 9. Open questions

- Who pays for storage and bandwidth: free tier with quotas, paid plans, or invite-only?
- How long should files stay in the library by default (30 days is assumed)?
- Is the service public, or limited to a closed group of learners?
- Which code languages matter most after Java?
- Should GitHub repo downloads be limited by size, or to the repos linked by the channel owner only?
- Hosting region and budget (this determines the egress IP and proxy strategy).
