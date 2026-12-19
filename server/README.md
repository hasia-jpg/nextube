# Nextube server

Java 21 and Spring Boot 4. Current status: **URL detection, inspect, tool status and download options (options to yt-dlp arguments)**. Downloads, jobs, transcripts and code extraction are still to be ported from `../reference/python-server` (see `../docs/BACKEND.md`).

## Requirements

- JDK 21
- Maven 3.9 or newer
- yt-dlp and ffmpeg on your PATH. On Windows: `winget install yt-dlp.yt-dlp Gyan.FFmpeg`, then open a new terminal.

## Run

```bash
cd server
mvn spring-boot:run          # http://localhost:8080
```

To add the Maven wrapper (so others do not need Maven installed): `mvn wrapper:wrapper`, then commit the generated `mvnw`, `mvnw.cmd` and `.mvn/`.

With the server running, start the frontend from the repository root (`pnpm dev`); it proxies `/api` to port 8080.

## Test

```bash
mvn test
```

## Endpoints

| Method and path | Purpose |
|---|---|
| `POST /api/inspect` | Preview a video, playlist or channel without downloading. Body: `{"url": "...", "includeShorts": false, "includeLive": false}` |
| `GET /api/system/status` | yt-dlp and ffmpeg availability and versions |
| `POST /api/jobs` | Queue a download (all `/api/jobs` calls need the header `X-Nextube-Session: <random id of 16 to 64 characters>`; there are no accounts). Body: `{"url": "...", "title": "...", "options": {"quality": "720p", "audioOnly": false}}`; only `url` is required |
| `GET /api/jobs`, `GET /api/jobs/{id}` | List jobs (newest first) or read one |
| `POST /api/jobs/{id}/pause`, `resume`, `cancel`, `retry` | Job control; a wrong state gives 409 `invalid_state` |
| `GET /api/jobs/{id}/files` | A finished job's files, each with a signed download link, and a ZIP link |
| `DELETE /api/jobs/{id}` | Delete a finished job and its files |
| `GET /api/files/{token}` | Download a file or ZIP from a signed link (no session header needed; links last 10 minutes) |
| `GET /api/jobs/{id}/events` | Server-sent events: `snapshot`, then `state`, `progress`, `log` |
| `GET /actuator/health` | Liveness check |

Errors always look like `{"code": "private", "message": "This video is private."}`.

```bash
curl -X POST http://localhost:8080/api/inspect -H "Content-Type: application/json" \
  -d '{"url":"https://www.youtube.com/playlist?list=PL..."}'
```

On Windows PowerShell use `curl.exe` and escape the quotes, or use `Invoke-RestMethod`.

## Settings (`src/main/resources/application.yml`)

| Property | Default | Meaning |
|---|---|---|
| `server.port` | 8080 | HTTP port (environment variable `PORT`) |
| `nextube.ytdlp.path` | `yt-dlp` | Executable to run |
| `nextube.ytdlp.timeout-seconds` | 60 | Kill yt-dlp after this long |
| `nextube.ffmpeg.path` | `ffmpeg` | Executable to run |
| `nextube.inspect.max-items` | 500 | Cap on videos shown for a playlist or channel |
| `nextube.data-dir` | `./data` (`NEXTUBE_DATA_DIR`) | Where downloads are kept: `sessions/<visitor>/<job>/files`, one folder per job |
| `nextube.cors.allowed-origins` | empty | Sites allowed to call the API directly from a browser (environment variable `NEXTUBE_CORS_ORIGINS`); see `docs/DEPLOYMENT.md` |
| `nextube.jobs.max-concurrent` | 2 | Jobs that run at the same time |
| `nextube.jobs.max-log-lines` | 500 | Log lines kept per job |
| `nextube.jobs.max-active-per-owner` | 3 | Unfinished downloads one browser session may have |
| `nextube.jobs.max-active-total` | 100 | Unfinished downloads the whole server accepts |
| `nextube.limits.inspect-per-minute` | 30 | Link lookups per address per minute |
| `nextube.limits.jobs-per-minute` | 10 | New jobs per address per minute |
| `nextube.limits.max-items-per-job`, `max-file-size-bytes`, `max-duration-seconds`, `max-job-bytes` | 100, 1 GiB, 4 h, 2 GiB | What one download job may fetch |
| `nextube.storage.max-session-bytes`, `max-total-bytes` | 3 GiB, 20 GiB | Stored files per visitor and overall |
| `nextube.retention.hours` | 24 | How long finished jobs and files are kept |
| `nextube.cookies.ttl-hours` | 24 (`NEXTUBE_COOKIES_TTL_HOURS`) | How long an uploaded cookies.txt is kept before it is deleted |
| `nextube.access-code` | empty (`NEXTUBE_ACCESS_CODE`) | Shared access code. Empty means the site is open. When set, every `/api` call needs it in the `X-Nextube-Access` header (see DEPLOYMENT.md) |
| `nextube.proxy` | empty (`NEXTUBE_PROXY`) | Proxy for every yt-dlp call, such as `http://user:pass@host:port` or `socks5://host:1080`. Use it when YouTube blocks the server's address |
| `nextube.download-secret` | random at start-up (`NEXTUBE_DOWNLOAD_SECRET`) | Signs download links |
| `nextube.limits.trust-forwarded-for` | false (`NEXTUBE_TRUST_FORWARDED_FOR`) | Read the visitor's address from `X-Forwarded-For` (only behind a proxy you control) |

## Layout

```
src/main/java/dev/nextube/
  core/      pure logic, no framework: URLs, inspect mapping, download options and yt-dlp arguments, error codes, formatting
  process/   ProcessRunner: external programs without a shell, with timeouts
  ytdlp/     YtDlpClient: builds yt-dlp commands
  download/  DownloadRunner: one yt-dlp run with retry passes, progress and cancel
  jobs/      JobManager (queue and states), job endpoints, live events, Janitor (clean-up)
  storage/   per-job folders, signed download links, ZIP, quotas
  files/     file list, delete and download endpoints
  inspect/   inspect endpoint and service
  system/    tool status endpoint
  api/       shared error handling
src/test/java/dev/nextube/   JUnit 5 tests
```

## If the first build fails

The Spring layer (controllers, services, configuration) has been compiled only against stand-in types, because the build environment had no Maven or Spring jars. The pure-Java parts and all 41 tests were compiled and run. If Maven reports an error, check these first:

1. `InspectService` imports `org.springframework.boot.json.JsonParser` and `JsonParserFactory`; if Boot 4 moved them, use Jackson's `JsonMapper` instead.
2. `pom.xml` uses Spring Boot 4 starter names (`spring-boot-starter-webmvc`, `spring-boot-starter-webmvc-test`) and parent version 4.1.2; bump to the latest 4.1.x if needed.
3. `VideoItem` uses `com.fasterxml.jackson.annotation.JsonProperty` so `isShort` and `isLive` keep their names in JSON.
4. `NextubeApplicationTests` needs `@SpringBootTest` from `spring-boot-starter-webmvc-test`.
