# Nextube: Roadmap and Risks

> **Note (December 2026):** parts of this document describe an earlier plan that included user accounts, a PostgreSQL job table, separate worker pools, Redis and object storage. The project has since decided to have **no accounts** and **no database**: jobs live in memory, files on local disk for 24 hours, and visitors are anonymous browser sessions. Where this document disagrees, `BACKEND.md` ("Decisions") and `DEPLOYMENT.md` are current.

Version 0.1 (draft) · November 17, 2026

## Delivery phases

| Phase | Scope | Outcome |
|---|---|---|
| 0. Foundations (2 weeks) | Spring Boot skeleton with URL detection, inspect and tool status (present in `server/`); Flyway schema; auth; job table and worker loop; Docker images | A job can be created, claimed by a worker and streamed to the UI |
| 1. MVP (6 to 8 weeks) | Port the downloader, transcripts and code extractor to Java; inspect, download (video, audio, subtitles), queue with live progress, library, transcripts with viewer, Java code extraction, cookies upload, settings | End-to-end for a single user on a playlist |
| 2. Learner features (3 to 4 weeks) | GitHub link collection and repo ZIPs, more code languages, conversion to MP4/WebM, full-text transcript search, notifications, OAuth | The complete study workflow |
| 3. Scale and polish (ongoing) | Quotas and billing if needed, egress proxy pool, OCR Beta, accessibility audit, analytics | Ready for public launch |

Design runs in parallel: Figma design system and screens during Phase 0, prototype review before Phase 1 build.

## Risks and mitigations

| Risk | Impact | Mitigation |
|---|---|---|
| YouTube Terms of Service restrict downloading; a public service increases exposure | Legal and takedown risk | Take legal advice before public launch; show a "use only what you may download" notice; consider limiting scope to personal use or permitted content |
| YouTube changes break extraction | Failed downloads | Pinned yt-dlp, weekly CI against the latest version, fast upgrade path |
| IP blocks on cloud servers | Transcripts and downloads fail | Throttling, backoff, resume, optional proxy pool, user cookies |
| Storage and bandwidth cost | Unsustainable spend | Retention windows, quotas, job size caps, lower default quality |
| Cookies are sensitive | Account compromise if leaked | Encryption, in-memory use, no logging, easy deletion, clear warnings |
| Code extraction heuristics miss or mis-cut code | Wrong or empty files | Show source and confidence, always offer the raw description, add language profiles and tests |
| Watch Skill is heavy | Cost and complexity | Keep it optional, Beta and isolated; evaluate accuracy before shipping |
| Porting from Python to Java changes behaviour, especially transcripts (no Java version of youtube-transcript-api) | Regressions and missing captions | Keep the Python tools as the reference; parity tests on a fixed sample of videos; ship transcripts last in Phase 1; Python sidecar as a fallback if needed |
