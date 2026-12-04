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
| `server.port` | 8080 | HTTP port |
| `nextube.ytdlp.path` | `yt-dlp` | Executable to run |
| `nextube.ytdlp.timeout-seconds` | 60 | Kill yt-dlp after this long |
| `nextube.ffmpeg.path` | `ffmpeg` | Executable to run |
| `nextube.inspect.max-items` | 500 | Cap on videos shown for a playlist or channel |

## Layout

```
src/main/java/dev/nextube/
  core/      pure logic, no framework: URLs, inspect mapping, download options and yt-dlp arguments, error codes, formatting
  process/   ProcessRunner: external programs without a shell, with timeouts
  ytdlp/     YtDlpClient: builds yt-dlp commands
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
