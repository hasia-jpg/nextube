# Figma Prompt: Nextube Frontend

Paste the block below into Figma.

> Note: this is the original brief. The delivered design chose a warm "Lamplit Library" palette (amber accent) and Manrope / Space Grotesk fonts instead of the cyan and Inter described here. The delivered design is the source of truth; see [FRONTEND.md](FRONTEND.md).

```
Design Nextube, a dark, developer-focused web app for learners to download YouTube videos, playlists and channels, fetch transcripts and subtitles, extract code from descriptions and pinned comments, and convert media. It is a website, desktop-first (1440px), with responsive tablet (834px) and mobile (390px) versions, and a dark theme (default) plus a light theme toggle.

VISUAL STYLE
- Feels like a code editor or terminal meets a modern SaaS dashboard (Linear, Vercel, VS Code).
- Dark palette: background #0B0F14, surface #121821, elevated #1A2230, border #263042, text #E6EDF3, muted #8B98A9.
- Accent: electric cyan #22D3EE with violet #8B5CF6 as secondary. Success #34D399, warning #FBBF24, error #F87171.
- Light theme: same structure, background #F7F9FC, surfaces white, same accents.
- Fonts: Inter for UI, JetBrains Mono for code, timestamps, file names and the log console.
- 8px grid, 12px card radius, subtle 1px borders, soft cyan glow on focus. Lucide icons.
- Logo: "Nextube" with a node-and-play-button mark.

LAYOUT
- Left sidebar: Dashboard, Download, Transcripts, Code Extractor, Convert, Library, Queue (with badge), History, Settings. Collapses to icons on tablet, bottom tab bar on mobile.
- Top bar: global "paste a YouTube link" field that auto-detects video, playlist or channel, plus theme toggle, notifications and avatar.

SCREENS
1. Landing page: hero "Download. Transcribe. Extract. Learn.", a URL input with a detect button, a feature grid (downloads, subtitles, transcripts, code, convert), a three-step "how it works", an animated terminal-style demo, and a footer with a "use only content you have the right to download" notice.
2. Dashboard: stat cards (downloads, transcripts, code files, storage used), active jobs with progress bars, recent library items, quick actions, and a system status chip ("yt-dlp up to date", "ffmpeg ready").
3. Download: after a URL is pasted, show a preview card (thumbnail, title, channel, video count) and a playlist or channel video table with checkboxes, range selector (start/end) and "since date". Options panel: quality (Best/1080p/720p/480p/360p), audio only (MP3/M4A), subtitles (language chips, manual vs auto), embed cover art/chapters/tags, include Shorts/Live (channels), speed limit, retry passes, skip already downloaded. Primary "Add to queue".
4. Transcripts: URL input, language priority chips plus an "any language" toggle, format chips (TXT, MD, JSON, SRT, VTT), timestamps toggle, "combine into one file" toggle, advanced settings (workers, delay, retries, proxy). Results: a status table per video (ok, cached, no captions, blocked, age restricted, error) with colored badges, plus a transcript viewer split view with a searchable timestamped transcript and copy and export buttons.
5. Code Extractor: URL input plus language selector (Java, Python, JavaScript, C++, Auto-detect), range, "wrap in class" toggle, "search comments" toggle. Results: a list of videos with code found (source badge: Description, Pinned comment, Uploader comment), a code preview in a VS Code-style editor with line numbers, "Download file" and "Download all as ZIP", and a "No code found, view description" fallback. A "Linked resources" section lists GitHub repo links found, with a "Download repo ZIP" action. A beta card, "Find code on screen (OCR)", for videos with no code in text, with a dashed border and a "Beta" badge.
6. Convert: drag-and-drop or pick from library, target format (MP3, M4A, MP4, WebM), quality and bitrate options, a before/after file size estimate, and a conversion queue.
7. Library: grid and list toggle; each item shows a thumbnail, title, type chips (Video, Audio, Subtitles, Transcript, Code), size and date. Folder tree on the left (one folder per playlist or channel, like "Bro Code / Java"), search, filters, bulk select, a detail drawer (preview, files list, re-download, convert, delete) and a storage meter.
8. Queue and Progress: job cards with progress bars, speed, ETA, pause/resume/cancel/retry, a collapsible monospace log console, and states: queued, running, paused, completed, failed (with a plain-language reason and a fix suggestion such as "Update yt-dlp").
9. History: filterable table of past jobs with status, date, source and re-run action.
10. Settings: Account, default output and quality, language preferences, a Cookies section (upload cookies.txt for age-restricted or members-only videos, with a clear privacy note and a "delete cookies" button), proxy, notifications, theme, and a Tools Status panel (yt-dlp version with update button, ffmpeg).
11. Auth: sign in, sign up, and a short onboarding modal.

STATES AND COMPONENTS
Design empty states, loading skeletons, error states, a "captions disabled" state, a "blocked by YouTube, retry later" banner, toasts, confirmation modals, tooltips, a toggle, a segmented control, language chips, status badges, progress bars, data tables, a code block with a copy button, and a drag-and-drop zone.

DELIVERABLES
A design system page (colors, type, spacing, components), all screens in desktop dark and light, key screens in tablet and mobile, a clickable prototype from Landing to Download to Queue to Library, and auto layout with components and variants.
```
