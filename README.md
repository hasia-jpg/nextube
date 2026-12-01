# Nextube

A dark, developer-focused website for learners to download YouTube videos, playlists and channels, fetch transcripts and subtitles, extract code from descriptions and pinned comments, and convert media, all from one dashboard.

Status: planning (documentation and Figma design phase).

## Documentation

| File | What it covers |
|---|---|
| [docs/PRD.md](docs/PRD.md) | Product requirements: goals, users, functional and non-functional requirements, metrics, open questions |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | System design: components, stack, job lifecycle, data model, API, storage, security, deployment |
| [docs/ROADMAP.md](docs/ROADMAP.md) | Delivery phases and risks |
| [docs/FIGMA_PROMPT.md](docs/FIGMA_PROMPT.md) | The master prompt for designing the frontend in Figma |

## Source tools this project builds on

- YouTube-Playlist-and-Channel-Downloader-CLI (downloads, subtitles, audio, retries, repair)
- YouTube-Transcript-Downloader (transcripts in txt, md, json, srt, vtt)
- youtube-java-extractor (code from descriptions and pinned comments)
- watch-skill (optional, Beta: find code on screen with OCR)

## Planned structure

```
nextube/
  docs/                 product and design documents
  apps/web/             Next.js frontend
  apps/api/             FastAPI service
  packages/core/        nextube_core: downloader, transcripts, code_extractor, events
  workers/              media, light and OCR worker images
  infra/                docker compose, deployment files
```

## Legal note

Downloading videos can conflict with YouTube's Terms of Service and with creators' rights. Use Nextube only for content you have the right to download, and get legal advice before any public launch.
