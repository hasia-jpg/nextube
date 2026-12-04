# Nextube

A dark, developer-focused website for learners to download YouTube videos, playlists and channels, fetch transcripts and subtitles, extract code from descriptions and pinned comments, and convert media, all from one dashboard.

Status: frontend prototype (mock data) plus a Java (Spring Boot) backend that can inspect links and report tool status. Downloads, jobs, transcripts and code extraction are being ported to Java from a Python prototype kept in `reference/python-server/`.

## Documentation

| File | What it covers |
|---|---|
| [docs/PRD.md](docs/PRD.md) | Product requirements: goals, users, functional and non-functional requirements, metrics, open questions |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | System design: components, stack, job lifecycle, data model, API, storage, security, deployment |
| [docs/ROADMAP.md](docs/ROADMAP.md) | Delivery phases and risks |
| [docs/BACKEND.md](docs/BACKEND.md) | Backend status: what is built in Java, what is left to port, and how it maps to the frontend |
| [docs/FRONTEND.md](docs/FRONTEND.md) | The delivered frontend: how to run it, screens, design tokens, and how to connect it to the API |
| [docs/FIGMA_PROMPT.md](docs/FIGMA_PROMPT.md) | The original prompt used to design the frontend in Figma |

## Source tools this project builds on

- YouTube-Playlist-and-Channel-Downloader-CLI (downloads, subtitles, audio, retries, repair)
- YouTube-Transcript-Downloader (transcripts in txt, md, json, srt, vtt)
- youtube-java-extractor (code from descriptions and pinned comments)
- watch-skill (optional, Beta: find code on screen with OCR)

## Project structure

The frontend lives in the repository root; the Java backend is in `server/`.

```
nextube/
  src/                  React + Vite frontend (present)
  public/               static assets
  index.html, package.json, vite.config.ts, tsconfig.json
  .figma/               Figma Make scripts (keep committed)
  docs/                 product, architecture and frontend documents
  server/               Spring Boot 4 / Java 21 backend (present: URL detection, inspect, tool status)
  reference/            Python prototype of the download service, kept as a test oracle until the port is done
  infra/                planned: docker compose and deployment files
```

## Run the frontend

Requires Node 22 and pnpm 10.

```bash
pnpm install
pnpm dev        # http://localhost:8443 (set PORT=5173 to change)
pnpm build
```

The app currently runs on mock data; see [docs/FRONTEND.md](docs/FRONTEND.md).

## Run the backend

Requires JDK 21, Maven 3.9 or newer, and yt-dlp and ffmpeg on your PATH. Details and endpoints are in [server/README.md](server/README.md).

```bash
cd server
mvn spring-boot:run     # http://localhost:8080
```

With both running, `pnpm dev` proxies `/api` to the Java server on port 8080.

## Legal note

Downloading videos can conflict with YouTube's Terms of Service and with creators' rights. Use Nextube only for content you have the right to download, and get legal advice before any public launch.
