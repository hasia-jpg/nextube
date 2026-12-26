# Nextube

A dark, developer-focused website for learners to download YouTube videos, playlists and channels, fetch transcripts and subtitles, extract code from descriptions and pinned comments, and convert media, all from one dashboard.

Status: working end to end. The React frontend talks to a Java (Spring Boot) backend that previews links, downloads, fetches and searches transcripts, extracts code (also from the picture of a video, Beta) and converts media, including files from your own computer. The Python prototype it was ported from is kept in `reference/python-server/`.

## Documentation

| File | What it covers |
|---|---|
| [docs/PRD.md](docs/PRD.md) | Product requirements: goals, users, functional and non-functional requirements, metrics, open questions |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | System design: components, stack, job lifecycle, data model, API, storage, security, deployment |
| [docs/ROADMAP.md](docs/ROADMAP.md) | Delivery phases and risks |
| [docs/BACKEND.md](docs/BACKEND.md) | Backend status: what is built, how it behaves, and how it maps to the frontend |
| [docs/FRONTEND.md](docs/FRONTEND.md) | The frontend: how to run and test it, screens, design tokens, and which API each screen uses |
| [docs/FIGMA_PROMPT.md](docs/FIGMA_PROMPT.md) | The original prompt used to design the frontend in Figma |

## Source tools this project builds on

- YouTube-Playlist-and-Channel-Downloader-CLI (downloads, subtitles, audio, retries, repair)
- YouTube-Transcript-Downloader (transcripts in txt, md, json, srt, vtt)
- youtube-java-extractor (code from descriptions and pinned comments)
- Tesseract (optional, Beta: find code on screen with OCR)

## Project structure

The frontend lives in the repository root; the Java backend is in `server/`.

```
nextube/
  src/                  React + Vite frontend (present)
  public/               static assets
  index.html, package.json, vite.config.ts, tsconfig.json
  .figma/               Figma Make scripts (keep committed)
  docs/                 product, architecture and frontend documents
  server/               Spring Boot 4 / Java 21 backend
  reference/            Python prototype of the download service, kept for reference
```

## Run the frontend

Requires Node 22 and pnpm 10.

```bash
pnpm install
pnpm dev        # http://localhost:8443 (set PORT=5173 to change)
pnpm build
```

The frontend needs the backend: start both. See [docs/FRONTEND.md](docs/FRONTEND.md).

## Run the backend

Requires JDK 21, Maven 3.9 or newer, and yt-dlp and ffmpeg on your PATH. Details and endpoints are in [server/README.md](server/README.md).

```bash
cd server
mvn spring-boot:run     # http://localhost:8080
```

With both running, `pnpm dev` proxies `/api` to the Java server on port 8080.

## Test

```bash
pnpm check:lib          # frontend logic
pnpm test               # screens, with a fake server
pnpm check:livecheck    # the live check itself, against a fake server
pnpm build && pnpm check:csp
cd server && mvn verify # backend
```

With the backend running, `node scripts/live-check.mjs --video "https://www.youtube.com/watch?v=VIDEO_ID"` tries every feature against real YouTube ([docs/DEPLOYMENT.md](docs/DEPLOYMENT.md)).

## Legal note

Downloading videos can conflict with YouTube's Terms of Service and with creators' rights. Use Nextube only for content you have the right to download, and get legal advice before any public launch.
