# Nextube

A dark, developer-focused website for learners to download YouTube videos, playlists and channels, fetch transcripts and subtitles, extract code from descriptions and pinned comments, and convert media, all from one dashboard.

Status: planning complete, frontend prototype added (mock data, no backend yet).

## Documentation

| File | What it covers |
|---|---|
| [docs/PRD.md](docs/PRD.md) | Product requirements: goals, users, functional and non-functional requirements, metrics, open questions |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | System design: components, stack, job lifecycle, data model, API, storage, security, deployment |
| [docs/ROADMAP.md](docs/ROADMAP.md) | Delivery phases and risks |
| [docs/FRONTEND.md](docs/FRONTEND.md) | The delivered frontend: how to run it, screens, design tokens, and how to connect it to the API |
| [docs/FIGMA_PROMPT.md](docs/FIGMA_PROMPT.md) | The original prompt used to design the frontend in Figma |

## Source tools this project builds on

- YouTube-Playlist-and-Channel-Downloader-CLI (downloads, subtitles, audio, retries, repair)
- YouTube-Transcript-Downloader (transcripts in txt, md, json, srt, vtt)
- youtube-java-extractor (code from descriptions and pinned comments)
- watch-skill (optional, Beta: find code on screen with OCR)

## Planned structure

```
nextube/
  docs/                 product and design documents
  apps/web/             React + Vite frontend (present)
  apps/api/             FastAPI service
  packages/core/        nextube_core: downloader, transcripts, code_extractor, events
  workers/              media, light and OCR worker images
  infra/                docker compose, deployment files
```

## Run the frontend

Requires Node 22 and pnpm 10.

```bash
cd apps/web
pnpm install
pnpm dev        # http://localhost:8443 (set PORT=5173 to change)
pnpm build
```

The app currently runs entirely on mock data; see [docs/FRONTEND.md](docs/FRONTEND.md).

## Legal note

Downloading videos can conflict with YouTube's Terms of Service and with creators' rights. Use Nextube only for content you have the right to download, and get legal advice before any public launch.
