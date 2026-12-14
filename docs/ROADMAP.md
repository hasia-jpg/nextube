# Nextube: Roadmap and Risks

Version 0.2 · December 7, 2026. The November plan assumed accounts, a database and worker pools; the project now has none of them (see `BACKEND.md`, "Decisions"). Phases below reflect what is actually built.

## Delivery phases

| Phase | Scope | State |
|---|---|---|
| 0. Foundations | Spring Boot skeleton, URL detection, inspect, tool status, process runner | Done |
| 1. Downloads | Download options and runner, in-memory job manager with pause, resume, cancel and retry, live SSE progress, anonymous sessions and limits, file delivery with signed links and ZIP, clean-up, Queue, Dashboard and Settings connected to the server | Built. Needs a real-world check against yt-dlp and a first deployment (Docker image not yet built or run) |
| 2. Remaining tools | Transcripts (txt, md, json, srt, vtt) with the same statuses as the Python tool, code extraction from descriptions and pinned comments, conversion to MP3, M4A, MP4 and WebM | Cookies upload is built (needs a real-video check). Transcripts: built end to end (parser, language choice, five formats, runner, job type, API, screen); not yet tried against real YouTube. Code extractor: built end to end (line scoring, Java wrapping, GitHub links, runner, job type, screen), not yet tried against real YouTube. Convert: built end to end (formats, ffmpeg arguments, progress, runner, job type, screen), not yet tried with real media. Not started: repository ZIPs, upload of local files |
| 3. Launch readiness | CI (done: `ci.yml`, `ytdlp-weekly.yml`, container smoke script, Compose file; not yet run on GitHub), proxy support, legal review, a decision on hosting and cost, accessibility audit | CI and packaging done; the rest not started |
| Later, only if needed | GitHub link collection and repo ZIPs, OCR "find code on screen" (Watch Skill, may be dropped), a database and accounts if the product ever needs history or several servers | Not planned |

## Risks and mitigations

| Risk | Impact | Mitigation |
|---|---|---|
| YouTube Terms of Service restrict downloading; an open public service increases exposure | Legal and takedown risk | Take legal advice before public launch; show a "use only what you may download" notice; consider limiting scope or running it privately |
| An open site with no accounts can be abused | Server overload, big bills | Per-address and per-session limits, job size caps, disk caps, 24-hour retention; run behind a proxy that passes the real client address; add a CAPTCHA or invite code if abuse appears |
| YouTube changes break extraction | Failed downloads | Keep yt-dlp current (rebuild the image), weekly CI against the latest version, a smoke test |
| IP blocks on cloud servers | Transcripts and downloads fail | Throttling, backoff, resume, optional operator proxy, user cookies |
| Deno missing or outdated | yt-dlp fails on YouTube | The status panel shows it; the Docker image installs it |
| Storage and bandwidth cost | Unsustainable spend | 24-hour retention, disk caps, job size caps, lower default quality |
| A restart loses the queue | Running downloads stop and results disappear | Accepted and documented; avoid deploying while jobs run; revisit only if it hurts |
| Single instance | No failover, limited capacity | Accepted; scale up the machine first; a shared job store would be a design change |
| Cookies are sensitive | Account compromise if leaked | Cleaned to YouTube and Google cookies, owner-only file that expires in 24 hours, a per-job copy removed after each run, never logged, deletable, clear warnings |
| The anonymous session id leaks (for example in a proxy log of the SSE URL) | Someone can see that browser's jobs | Random 122-bit id; restrict who can read proxy logs; short retention makes the damage limited |
| Code extraction heuristics miss or mis-cut code | Wrong or empty files | Show source and confidence, always offer the raw description, add language profiles and tests |
| Porting from Python to Java changes behaviour, especially transcripts (no Java version of youtube-transcript-api) | Regressions and missing captions | Keep the Python tools as the reference; parity tests on a fixed sample of videos; Python sidecar as a fallback if needed |
