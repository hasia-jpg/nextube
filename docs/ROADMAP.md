# Nextube: Roadmap and Risks

Version 0.1 (draft) · November 17, 2026

## Delivery phases

| Phase | Scope | Outcome |
|---|---|---|
| 0. Foundations (2 weeks) | Refactor `nextube_core` with events; Docker images; database schema; auth | Modules run as library functions in a worker |
| 1. MVP (4 to 6 weeks) | Inspect, download (video, audio, subtitles), queue with live progress, library, transcripts with viewer, Java code extraction, cookies upload, settings | End-to-end for a single user on a playlist |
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
