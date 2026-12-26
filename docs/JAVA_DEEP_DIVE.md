# Nextube backend: a deep dive into the Java

This is a guided tour of `server/src/main/java/dev/nextube`, about 7,800 lines in 94 files. It explains how the pieces fit, why they are shaped the way they are, and what to watch for when you change them. It is written for someone who can read Java and wants to understand this codebase, not for someone learning Spring.

Where the other documents say *what* the server does ([BACKEND.md](BACKEND.md)) or *what was decided* ([ARCHITECTURE.md](ARCHITECTURE.md)), this one says *how the code does it*.

---

## 1. The mental model

### 1.1 One sentence

A visitor pastes a YouTube link; the server turns that into a **job** held in memory; a worker thread runs an external program (**yt-dlp** or **ffmpeg**) for that job; the program writes files into a folder owned by the visitor's anonymous session; the browser follows progress over **Server-Sent Events** and finally fetches the files through short-lived **signed links**. A timer deletes everything after 24 hours.

### 1.2 Three layers, and one rule

```
  Spring edge        controllers, config, interceptors   <- knows HTTP, JSON, beans
       |
  Runners            DownloadRunner, TranscriptRunner,   <- no Spring; talk to the outside world
       |             CodeRunner, ConvertRunner              only through small interfaces
  Pure core          core/, transcripts/, code/,         <- no I/O at all: text in, text out
                     convert/ (args, parsing)
```

**The rule: dependencies point downward only.** The pure core never imports a runner, and a runner never imports Spring. That is why almost everything can be tested without starting a server, a database, a browser, or a real `yt-dlp`.

### 1.3 Five patterns that repeat everywhere

Once you spot these, the code reads quickly.

| Pattern | Where | Why |
|---|---|---|
| **Records with validation in the compact constructor** | `DownloadOptions`, `TranscriptOptions`, `CodeOptions`, `ConvertOptions` | A value that exists is a value that is valid. A bad request fails at the first moment it is turned into an object, with a `NextubeException`, so no later code re-checks |
| **Errors are data: `ReasonCode`** | `core/ReasonCode`, `NextubeException`, `ApiExceptionHandler` | One enum holds the stable error code, HTTP status and plain-language message. Everything that can fail throws `NextubeException(ReasonCode)`; one handler turns it into `{"code","message"}` |
| **Seams for the outside world** | `CommandExecutor` (processes), `Sleeper` (waiting), `Clock`/`LongSupplier` (time), `Function<String,Map>` (JSON parsing) | Tests hand in fakes. A transcript job that really waits 30 seconds between retries runs in milliseconds in a test |
| **No shell, ever** | every place that starts a process | Commands are `List<String>`; a URL goes after `--`; a file name goes after `-i`. Nothing is quoted because nothing is parsed by a shell |
| **One lock, never held during work** | `JobManager` | State changes are short and under one lock; the long-running work happens outside it. See 5.1 |

---

## 2. A request's life, end to end

Follow one download from click to ZIP. Every box names the class that does it.

```
Browser                        Server
-------                        ------
paste link ----POST /api/inspect---> InspectController -> ClientLimits.checkInspect
                                      -> InspectService -> YoutubeUrls.classify (validate)
                                      -> YtDlpClient.dumpJson  (runs yt-dlp --dump-single-json)
                                      -> InspectBuilder -> InspectResponse (preview)
<-------- preview with videos --------

press "Add to queue"
           ---POST /api/jobs-------> AccessGateConfig interceptor (only if a code is set)
                                      JobsController.create
                                        SessionId.require      (who is this?)
                                        ClientLimits.checkCreate
                                        StorageQuota.checkRoom
                                        YoutubeUrls.classify   (valid link?)
                                        DownloadOptions        (valid options? throws if not)
                                        JobManager.create      (limits per owner / server)
<------ JobView (state=queued) -------

           ---GET .../events------> JobsController.events -> JobManager.subscribe
                                      virtual thread: stream(subscription, emitter)

                                    worker (virtual thread) JobManager.runJob
                                      slots.acquire          (at most N jobs run at once)
                                      JobsConfig lambda -> cookies.copyTo -> DownloadRunner.run
                                        DownloadArgs.build   (options -> yt-dlp arguments)
                                        StreamingProcess.run (starts yt-dlp, reads lines)
                                        ProgressLine.parse   (progress lines -> percent)
<--- SSE: snapshot, progress, log ---  EventBus.publish -> Subscription queue -> emitter.send
<--- SSE: state=completed ----------   JobManager.setState(COMPLETED); stream ends

open files
           ---GET /api/jobs/{id}/files--> FilesController.files
                                         JobStorage.listFiles + DownloadLinks.sign (10-minute links)
<------ files + signed URLs ---------

click a link
           ---GET /api/files/{token}--> FilesController.download
                                         DownloadLinks.verifyDetailed (signature, expiry)
                                         JobStorage.resolveFile (path safety)
<------ the file (or a streamed ZIP) --

24 hours later:  Janitor.runOnce deletes the job and its folder.
```

Two things to notice:

1. **The session id never reaches the disk or a URL.** Files live under a hash of it (`JobStorage.keyOf`), and signed links carry that hash, not the id.
2. **The HTTP request thread is never the worker.** `create` returns immediately with a queued job; a separate virtual thread does the work. The browser's view of the job comes from events, not from the request that created it.

---

## 3. Package `core`: the pure foundation (24 files)

Nothing here starts a process, opens a file or touches the network (the two exceptions are noted). It is the most heavily tested package because it is cheap to test.

### 3.1 Errors

- **`ReasonCode`**: an enum of 18 entries; each is `(code string, HTTP status, message)`. Example: `RATE_LIMITED("rate_limited", 429, "Too many requests...")`. The code string is part of the API contract: the frontend branches on it (`access_required`, `blocked`, ...), so **never rename one casually**.
- **`NextubeException`**: carries a `ReasonCode`; three constructors (default message, with cause, with a specific message). The handler uses `e.getMessage()` so a specific message ("quality must be one of [...]") reaches the user while the HTTP status still comes from the reason.
- **`DownloadFailedException`**: a job-level failure, with the reason worked out from yt-dlp's last error line.
- **`JobInterruptedException`**: *not a failure*. It means "the person paused or cancelled". It is how a stop request travels up through the runners (see 5.1, "stop requests").

### 3.2 `YoutubeUrls` and `YoutubeUrl`: the front door for every link

`classify(String)` returns `Optional<YoutubeUrl>` with a `Kind` (`VIDEO`, `PLAYLIST`, `CHANNEL`), an id and a **normalised URL that is safe to hand to yt-dlp**. It is deliberately strict:

- only hosts in a fixed set (`youtube.com`, `www.`, `m.`, `music.`, `youtu.be`); any other host, any user-info (`user@host`), any custom port is rejected;
- it also accepts a bare video id (11 characters) or a bare `@handle`;
- `watch?v=ID&list=PL...` is a **playlist** (the list wins); an auto-generated "mix" list (`RD...`) is endless, so the link is treated as the single video;
- the rebuilt URL is made from the validated parts, never echoed from the input.

This is a security control as much as a parser: because only canonical YouTube URLs ever reach yt-dlp, a pasted link cannot make the server fetch an internal address or a different site. `channelTabUrls` builds the `/videos`, `/shorts` and `/streams` tab URLs for a channel.

### 3.3 `DownloadOptions`: validation by construction

A 16-component record. The **compact constructor** (`public DownloadOptions { ... }`) both defaults and validates: `quality = quality == null ? "best" : quality`, then checks the value against `DownloadFormats.QUALITIES`. Components are boxed (`Boolean`, `Integer`) so "field not sent" (null) differs from `false`; after the constructor runs, none are null except the documented optional ones.

Why it works with Jackson: the record's canonical constructor is what Jackson calls when it reads the JSON body, so **a bad option throws while the request body is being read**. `ApiExceptionHandler.handleBadRequest` walks the cause chain to find the `NextubeException` Jackson wrapped, so the user still gets the specific message.

Things it bounds on purpose: at most 10 subtitle languages, 2000 selected ids, `retryPasses` between 1 and 10, a real calendar date for `sinceDate` (`LocalDate.parse`, not just a regex).

### 3.4 `DownloadArgs`: options become a yt-dlp command

Pure function `build(options, kind, sourceName, baseDir, archiveFile, cookiesFile, proxy, limits)` → `List<String>`. Worth knowing:

| Option | Becomes | Note |
|---|---|---|
| quality | `-f bv*[height<=720]+ba/b[height<=720]` | audio-only uses `bestaudio/best` |
| output | `-o <dir>/<name>/%(playlist_index)03d - %(title)s [%(id)s].%(ext)s` | a literal `%` in a folder name is doubled, because yt-dlp reads `%` in templates |
| selected videos | `--match-filters id ~= "^(?:a|b|c)$"` | ids are validated to `[A-Za-z0-9_-]`, which is why they are safe inside a regex |
| server limits | `--max-downloads`, `--max-filesize`, `--match-filters duration <=? N & !is_live` | **all conditions go in ONE `--match-filters`** joined by `&`: several flags mean "any of", but every condition must hold |
| resume | `--continue`, `--no-abort-on-error`, `--download-archive archive.txt` | the archive file is what lets a retry skip finished videos |

Everything after is added by the caller: progress template, then `--`, then the URL.

### 3.5 `ProgressLine`: reading yt-dlp's progress

yt-dlp is told to print `NXT|status|downloaded|total|estimated|speed|eta|index|count` per update (`TEMPLATE`, used with `--newline`). `parse` accepts only lines starting `NXT|` with exactly 8 fields (anything else is ordinary yt-dlp output, returned as empty), and treats `NA`/`None` as null. `overallPercent()` combines the file's fraction with the playlist position: `((index-1) + fraction) / count`, **capped at 99.9** because 100 is reserved for "the job finished" (which only `JobManager` sets).

### 3.6 Two error classifiers, deliberately separate

| Class | Input | Output | Used for |
|---|---|---|---|
| `YtDlpErrors.classify` | yt-dlp's error text | a `ReasonCode` | machine decisions: retry or not, which status to record (`blocked`, `private`, ...) |
| `FailureAdvice.classify` | a job's final failure message | a human *reason + fix* pair | what the Queue card shows |

`FailureAdvice` is an **ordered rule list; first match wins**, so order matters. The job-level rules ("nothing could be converted", "no transcripts could be made") are first, because their messages can contain words (such as "age restricted") that a later, more general rule would wrongly claim.

### 3.7 Smaller pieces

- **`RateLimiter`**: fixed-window counter per key, in a synchronized `HashMap`. When the table passes 10,000 keys it drops finished windows, so memory stays bounded. A second constructor takes a nano clock, which is how tests move time.
- **`SessionId`**: only checks the *shape* (16 to 64 of `[A-Za-z0-9_-]`). The id is a bearer secret; the shape check keeps a malformed value out of logs and keys.
- **`AccessCode`**: stores only the SHA-256 of the configured code and compares hashes with `MessageDigest.isEqual`. Hashing first makes the comparison independent of the guess's length, and `isEqual` does not stop at the first different byte (constant time).
- **`CookieFile.clean`**: validates a pasted `cookies.txt` as Netscape format, **keeps only `youtube.com` and `google.com` cookies**, drops malformed lines and control characters, caps size, and never puts any of the file in an error message.
- **`InspectBuilder`**: assembles the preview from yt-dlp JSON; for channels you call `addTab` per tab and it de-duplicates ids, caps the list (`truncated` flag), and strips the " - Videos" suffix yt-dlp adds to channel titles.
- **`Formatting`**: display helpers (`duration`, `size`, `speed`, `eta`) and **`safeName`**, which removes characters that are illegal in Windows file names, collapses whitespace and trims dots. Every file or folder name that comes from a video title goes through it.

---

## 4. Packages `process`, `ytdlp`, `inspect`: talking to yt-dlp

### 4.1 Two ways to run a program

- **`ProcessRunner.run(command, timeout)`**: for short calls that return output (used by `YtDlpClient`). It starts the process, **closes its stdin**, and drains stdout and stderr on two virtual threads so a chatty program cannot block on a full pipe. On timeout it kills the process and throws `TimeoutException`.
- **`CommandExecutor` / `StreamingProcess`**: for long jobs. `run(command, onLine, shouldStop)` merges stderr into stdout, reads **UTF-8** (it also sets `PYTHONIOENCODING`/`PYTHONUTF8`, because Python on Windows otherwise writes pipes in the local code page), and calls `onLine` per line.

The important part is the **watcher**: a virtual thread polls `shouldStop` every 200 ms. When it turns true it calls `killTree`, which destroys every *descendant* of the process before the process itself. That matters because yt-dlp starts ffmpeg, and on Windows `yt-dlp.exe` starts a child; killing only the parent would leave ffmpeg running. After the process ends, if the watcher had stopped it, `run` throws `JobInterruptedException`.

`CommandExecutor` exists purely as a seam: `DownloadRunner`, `TranscriptRunner`, `CodeRunner` and `ConvertRunner` all take one, and their tests pass a scripted fake.

### 4.2 `YtDlpClient` and the inspect flow

`dumpJson(url, flat, playlistEnd, noPlaylist)` builds `yt-dlp --dump-single-json --no-warnings --socket-timeout 20 [--flat-playlist] [--playlist-end N] [--no-playlist] -- <url>`. A non-zero exit becomes a `NextubeException` whose reason comes from `YtDlpErrors.classify(stderr)`; an `IOException` (cannot start) becomes `TOOL_MISSING`; a timeout becomes `TIMEOUT`.

`InspectService.inspect` decides *how much* to ask for: a single video gets the full JSON (so captions are known); a playlist uses `--flat-playlist` (fast, titles and ids only); a channel reads the videos tab and, if asked, shorts and streams. If the *first* tab fails the whole call fails; later optional tabs may simply not exist, so their failures are swallowed.

---

## 5. Package `jobs`: the heart of the system

### 5.1 `JobManager` (536 lines)

This single class is the state machine, the queue and the event source. Read it in this order.

**What it holds.** A `LinkedHashMap<String, Job> jobs` guarded by one `lock`. `Job` is a private mutable class (id, owner, sequence, state, progress, logs, failure reason, `runId`, `stopRequested`...). Callers never see it; they get immutable `JobView` records.

**The state machine.**

```
              pause (queued)                 resume
   +-----------------------------> PAUSED -------------+
   |                                  ^  |              |
QUEUED --worker starts--> RUNNING ----+  | cancel       v
   ^                          |  pause   |           QUEUED (again)
   |                          |(running) v
   |   retry                  +--> COMPLETED
   +----------------- FAILED <---+--> FAILED      (any runner exception)
   +----------------- CANCELLED <-- cancel
```

Terminal states are `COMPLETED`, `FAILED`, `CANCELLED`; only the last two can be retried. An action that does not fit the current state throws `InvalidTransitionException`, which the API turns into HTTP 409.

**Lock discipline (the key idea).** Every change happens under `lock`, and **the lock is never held while a runner works**. `runJob` takes it only for the quick transitions around the run:

```java
slots.acquire();                          // wait for a free worker slot (no lock held)
synchronized (lock) { ...QUEUED -> RUNNING... }
runner.run(work, attempt, new Context(job));   // long work, NO lock
synchronized (lock) { ...-> COMPLETED / PAUSED / CANCELLED / FAILED... }
```

Inside the runner, the `Context` (what the runner reports to) takes the lock briefly for each log line or progress update.

**The `runId` trick.** Pausing or cancelling a job that is still *queued* cannot interrupt anything, because its scheduled task is already waiting for a slot. So `pause`/`cancel` increments `job.runId`, and `runJob` begins with `if (job.state != QUEUED || job.runId != runId) return;`. A superseded task quietly does nothing. This avoids tracking and cancelling futures.

**Stop requests for a *running* job.** `pause`/`cancel` set `job.stopRequested` (a `volatile` field the worker reads without the lock) and log a line. `Context.shouldStop()` returns it; the runners pass `ctx::shouldStop` down to `StreamingProcess`, whose watcher kills the process and throws `JobInterruptedException`. `runJob` catches that and sets `PAUSED` or `CANCELLED` depending on which was requested. **Pause is "kill the process, keep the partial files"**; resume simply re-runs the job, and `--continue` plus the archive file pick up where it stopped.

**Limits.** `Limits(maxConcurrent, maxLogLines, maxActivePerOwner, maxActiveTotal)`; defaults 2, 500, 3, 100. `maxConcurrent` is a `Semaphore`. `checkRoomFor` counts unfinished jobs (queued, running, paused) per owner and in total before `create` and `retry`.

**Ownership.** `find(owner, id)` throws `JobNotFoundException` both when the job does not exist and when it belongs to someone else, so the API never reveals that another visitor's job id exists.

**Threads.** Work runs on `Executors.newVirtualThreadPerTaskExecutor()`. Virtual threads are cheap while blocked on a process, which suits "one thread per running job" with no pool tuning.

**Events.** `setState`, `applyLog` and `applyProgress` each update the job and `bus.publish(...)`. `subscribe` takes the lock, creates a queue on the bus and builds a snapshot *inside the same lock*, so **the snapshot and the queue are consistent**: every change after the snapshot is in the queue, none is lost or duplicated.

**Progress throttling.** `Context.progress` drops reports closer than `progressIntervalNanos` (500 ms) unless the value is 100, so a fast download does not flood the event stream.

**Failure path.** Any `Throwable` from the runner becomes `FAILED`: the message goes through `FailureAdvice.classify` for the card's reason and fix, and `[error] <message>` is appended to the job's log.

### 5.2 `EventBus`, `Subscription`, `JobEvent`

`EventBus` maps job id to a set of `LinkedBlockingDeque`s (capacity 1000). `publish` never blocks: if a listener's queue is full it **drops the oldest event** (`pollFirst`) and retries, so a stalled browser tab cannot slow a download. `JobEvent` is a *sealed interface* with three records (`StateEvent`, `ProgressEvent`, `LogEvent`); `type()` doubles as the SSE event name. `Subscription` is `AutoCloseable`: closing unregisters the queue.

### 5.3 The SSE endpoint (`JobsController.events`)

1. `SessionId.require(header, queryParam)`: the session may come from the query because **a browser's `EventSource` cannot set headers**.
2. `manager.subscribe(...)` (404 before any stream starts for a missing or foreign job).
3. An `SseEmitter(0L)` (no timeout) and a **virtual thread** running `stream(...)`: send a `snapshot` event, finish immediately if the job is already terminal, otherwise loop on `subscription.events().poll(PING_SECONDS, ...)`, sending each event, and a `ping` comment when nothing happens (keeps proxies from closing an idle connection). A terminal `StateEvent` completes the emitter.
4. `emitter.onCompletion/onTimeout/onError` all run `stop`, which closes the subscription and interrupts the worker, so a closed tab never leaks a thread or a queue.

The headers `Cache-Control: no-cache` and `X-Accel-Buffering: no` stop proxies from buffering the stream.

### 5.4 `JobsController.create`: one endpoint, four job types

The order of checks is deliberate: **cheap and identity checks first, expensive last**.

```
SessionId.require -> ClientLimits.checkCreate (per-address rate) -> StorageQuota.checkRoom
  -> type switch:
     "convert"    -> createConvert   (no URL needed; source is a finished job)
     YoutubeUrls.classify(url)       (400 invalid_url if not YouTube)
     "transcript" -> createTranscript
     "code"       -> createCode
     default      -> download: options validated by DownloadOptions, label from formatLabel()
  -> manager.create(owner, NewJob)
```

Each `create*` method follows the same shape: validate ids with `distinctIds` (11-character ids, duplicates dropped, first wins), enforce a per-type cap (500 transcript videos, 200 code videos, 50 convert files, and the global `max-items`), build the options record (which validates and clamps), and hand `manager` a `NewJob`.

`createConvert` is the security-sensitive one: it looks up the source job with `manager.get(owner, id)` (ownership), requires it to be `completed`, checks each file's extension against an allow-list, and resolves each path with `JobStorage.resolveFile` (path safety), so a request can never point ffmpeg at a file outside that job's `files` folder.

**A known awkwardness:** `NewJob` and `DownloadJob` each carry up to three optional "specs" (transcript, code, convert) and several overloaded constructors to keep older callers compiling. It works, but a `sealed interface JobSpec` with one record per type would be cleaner (see section 11).

### 5.5 `JobsConfig`: the dispatch

One lambda is the `JobRunner` for every type. For each run it: finds the job folder; **copies the session's cookies** into `<job>/cookies.txt` (yt-dlp rewrites the file it is given, so it must be a private copy), unless the job is a convert job (which never talks to YouTube); runs the right runner (`transcript`, `convert`, `code`, or the download runner); and **deletes the cookie copy in a `finally`**, success or failure. The `.requireTranscripts()` / `.requireFiles()` / `.requireConverted()` calls turn "the runner finished but produced nothing" into a failed job.

### 5.6 `Janitor`

A timer (single daemon thread, first run one minute after start, then every `sweep-minutes`). `runOnce` does three things in order:

1. **Expire**: `jobs.removeFinishedBefore(now - retention)` returns the removed refs; their folders are deleted.
2. **Orphans**: folders on disk that no job points at (a restart empties the in-memory map) and that are older than the grace period (15 minutes) are deleted. "Age" is the *newest modification inside the folder* (`JobStorage.newestModification`), so a folder still being written is never mistaken for garbage. Because there is no database, **every folder left by a restart is garbage**; that is why the grace is short.
3. **Space cap**: while total bytes exceed `max-total-bytes`, remove the oldest *finished* job. Queued, running and paused jobs are never evicted.

The `Settings` record and an injected `Clock` make it testable without waiting.

---

## 6. Package `download`: `DownloadRunner`

`run(job, ctx, jobDir, cookiesFile, proxy)` is a loop of up to `retryPasses` runs of the same yt-dlp command. Because the command includes `--no-abort-on-error` and `--download-archive`, each pass **retries only the videos that failed**; finished ones are skipped.

Details worth understanding:

- **Exit codes.** `0` means done. `101` means yt-dlp stopped because `--max-downloads` was reached, which is the server's limit working, not a failure, so the job completes with a log line. Anything else triggers the next pass; after the last, a `DownloadFailedException` carries the last `ERROR:` line, classified by `YtDlpErrors`.
- **`handleLine`** separates *our* progress lines from ordinary output. Progress goes to `ctx.progress` (throttled to one per 250 ms); a line starting `ERROR:` is remembered as the last error; everything else is logged.
- **`SizeGuard`**: a job can hit its size limit mid-download. Every two seconds (while lines arrive) it measures the job folder with `DiskUsage.bytesIn`; if over `maxJobBytes`, it flags `exceeded`, and the `stop` supplier `ctx.shouldStop() || guard.exceeded` makes the executor kill yt-dlp. The `catch (JobInterruptedException)` then distinguishes "the person stopped it" from "we stopped it for size" and throws the right exception.
- It uses a nano-clock seam (`LongSupplier`) so throttling tests need no real time.

---

## 7. Package `storage`: where files live, and how they leave

### 7.1 `JobStorage`: the path-safety boundary

Layout: `<data-dir>/sessions/<ownerKey>/<jobId>/{files/..., archive.txt, captions/...}`. `ownerKey` is the first 32 hex characters of SHA-256 of the session id; `jobId` is 1 to 32 letters or digits. `jobDir` **validates both against regexes** before building a path, so no id can contain `..` or a separator.

`resolveFile(ownerKey, jobId, relative)` is the single function that turns outside text (a path from a signed link, or from a convert request) into a real path. It refuses, in order: empty, leading `/`, backslash, NUL; any `.`, `..` or empty segment; a path that does not start with the job's `files` folder after `normalize()`; hidden files (any segment starting `.`) and temporary files (`.part`, `.ytdl`, `.tmp`, `.temp`); and finally it calls `toRealPath()` and re-checks the result is **still inside** the real `files` folder and is a regular file, which defeats symlinks. Two layers (lexical, then real path) because each catches things the other misses.

`listFiles` uses the same `isDeliverable` rule, so **a file you cannot download is never listed**, and `ZipStreamer` re-resolves every entry as it writes.

### 7.2 `DownloadLinks`: signed, expiring links

A link is `base64url(payload) "." base64url(HMAC-SHA256(payload))`. The payload is five newline-separated fields: kind (`f` file or `z` zip), **owner key** (hash, never the session id), job id, expiry (epoch seconds), path. `verifyDetailed` decodes, recomputes the MAC and compares with `MessageDigest.isEqual`, parses, then checks expiry, returning a `Verification(target, expired)` so the API can answer "expired" (410) differently from "not found" (404). A link cannot be altered (the MAC would fail) or extended (expiry is inside the signed data). If no secret is configured, a random 32-byte one is made at start-up: links then stop working after a restart, which is harmless for ten-minute links.

The reason links exist at all: a browser downloads with a plain `<a href>`, which cannot carry the session header, and the session id must never go in a URL.

### 7.3 The rest

- **`ZipStreamer`**: writes a job's files as a ZIP straight to the response stream with **no temp file** and compression level `NO_COMPRESSION` (media is already compressed; this is also fast). A file deleted mid-write is skipped rather than aborting the archive.
- **`ContentDispositions.attachment`**: always `attachment` (so a browser saves instead of displaying; a hostile `.html` could otherwise run in the site's origin), strips quotes, backslashes, slashes, semicolons and control characters from the plain name so a file name can never inject header fields, and adds an RFC 5987 `filename*=UTF-8''...` for the exact name.
- **`StorageQuota`**: `checkRoom(ownerKey)` refuses a new job when the visitor's folder or the whole area is full. **`DiskUsage`**: sums regular files without following symlinks, ignoring files that vanish mid-walk.
- **`CookieStore`**: one file per session at `<data-dir>/cookies/<hash>.txt`, written to a temp file and moved into place atomically, owner-only permissions where the OS has them, expiring after `ttl-hours`; `copyTo` gives a job its private copy; its own timer sweeps expired files. It lives **outside** `sessions/` so neither the quota nor the orphan sweep touches it.

---

## 8. Package `api`, `files`, `system`: the HTTP edge

- **`ApiExceptionHandler`** (`@RestControllerAdvice`): one error body `{"code","message"}`. `NextubeException` → its reason's status; `JobNotFoundException` → 404 `job_not_found`; `InvalidTransitionException` → 409 `invalid_state`; JSON/validation errors → 400, unwrapping a nested `NextubeException` from Jackson first.
- **`ClientLimits`**: three `RateLimiter`s (inspect 30/min, job creation 10/min, wrong access codes 10/min) keyed by client address. `clientAddress` reads `X-Forwarded-For` **only** when `trust-forwarded-for` is on (otherwise anyone could spoof their address by sending the header). It takes the *first* entry, since the proxy appends the real client.
- **`AccessGate`** + **`AccessGateConfig`**: when `nextube.access-code` is set, an interceptor on `/api/**` calls `gate.allows(request)` and throws `ACCESS_REQUIRED` if false. Exempt: `OPTIONS`, `/api/access`, `/api/files/**`. A *wrong* code (not a missing one) is counted against the address. It is an **interceptor, not a servlet filter**, so the thrown exception goes through `ApiExceptionHandler` and the CORS headers are already on the response.
- **`CorsConfig`**: allows the configured origins, methods `GET POST PUT DELETE OPTIONS`, and the headers `Content-Type`, `Accept`, `X-Nextube-Session`, `X-Nextube-Access`. In production the Vercel rewrite makes calls same-origin, so CORS only matters when calling the backend directly.
- **`CookiesController`**: `GET`/`PUT`/`DELETE /api/cookies`. `PUT` reads the body itself with a hard cap (`readNBytes(MAX + 1)` after checking `Content-Length`), cleans it with `CookieFile`, stores it, and returns counts, never content.
- **`FilesController`**: lists files with signed links, deletes a finished job (`manager.delete` first, which refuses unfinished jobs, then `storage.deleteJob`), and serves `/api/files/{token}`: a file as `FileSystemResource` (Spring answers `Range` requests itself) or a ZIP written straight to the response, both with `nosniff` and `no-store`.
- **`UploadController`**: `POST /api/uploads?name=` streams the raw request body to disk and registers it as a finished job (`JobManager.addFinished`), so a file from the person's own computer can be converted like any other. Checks the name, the size limit and the visitor's space (again every 64 MB); a half-sent file is deleted.
- **`SystemController`** / **`ToolStatusService`**: runs `yt-dlp --version`, `ffmpeg -version`, `deno --version` and `tesseract --version` through `ProcessRunner` and parses them with `ToolVersions`.

---

## 9. The three job-type packages

All three follow the same recipe: **pure logic + one runner + an options record + an index**. They differ in what the pure logic is.

### 9.1 `transcripts`

**`SubtitleParser`** (the interesting part). YouTube's *automatic* captions are "rolling": each cue shows two lines, and the first line repeats the second line of the previous cue, so a naive read prints every sentence two or three times. The parser:

1. splits into blocks on blank lines, finds the `-->` line in each, parses the time (`HH:MM:SS.mmm` or `MM:SS,mmm`, hours optional), strips tags and decodes entities;
2. decides whether the file is *rolling* by looking for **inline timing tags** (`<00:00:01.000>`) or `<c>` tags;
3. in rolling mode, drops any line that was already in the previous cue or equals the last line emitted, so each line appears once, at the time it first appeared; in normal mode it leaves cues alone, so a speaker who really says "No." twice keeps both;
4. sorts by start time and repairs overlaps and empty cues (`fixEnds`).

**`LanguageChooser`** encodes the policy: a *written* caption in any priority language beats an *automatic* one; automatic captions only count in the **original** language (the `*-orig` track, or the video's own language), because yt-dlp also lists machine translations into every language; "any language" falls back to the video's own language. Keys are sorted first so the result never depends on map iteration order.

**`TranscriptRenderer`** produces TXT, MD, JSON, SRT, VTT and the combined markdown. Notable: markdown is *escaped* so caption text cannot become a heading, link or HTML; VTT text is HTML-escaped (so `-->` cannot appear); JSON is written by a small hand-made `quote()` (no library needed); timestamps in MD link to `https://youtu.be/ID?t=SECONDS`.

**`TranscriptRunner`** (the orchestration; ~500 lines). Per video:

```
stop check -> already blocked? mark SKIPPED -> invalid id? ERROR
 -> pause between videos (delayMillis)
 -> readCache (captions/<id>.vtt + .meta)  -> CACHED, no network
 -> withRetries { yt-dlp --dump-json }      -> VideoInfo (caption lists)
 -> LanguageChooser.choose                  -> NO_TRANSCRIPT if none
 -> withRetries { yt-dlp --write-subs/--write-auto-subs --sub-langs KEY }
 -> find the .vtt, SubtitleParser.parse     -> NO_TRANSCRIPT if empty
 -> writeCache, render each format into files/NN - Title.ext
```

`withRetries` (a thin wrapper over the shared `Retries.run` in `dev.nextube.download`, used by both `TranscriptRunner` and `CodeRunner`) retries only *temporary* reasons (`BLOCKED`, `TIMEOUT`, `ERROR`) with growing pauses (2x, 4x, 8x the delay, capped at 30 s); private, unavailable and age-restricted videos fail at once. **When a video is still blocked after its retries, `blocked` is set and every later video is `SKIPPED` without a request**: a server that said "no" is not asked again. yt-dlp reports a refused *subtitle* request as a warning with exit code 0 and no file, so a missing file plus a 429-looking message is also treated as a block. Safety: ids must be exactly 11 safe characters, and a caption key that looks like an option (`--exec`) is never passed to yt-dlp.

### 9.2 `code`

**`LineScorer`** classifies each line as `CODE`, `PROSE`, `BLANK` or `NEUTRAL` from weighted signals: a trailing `;` or brace, a language *starter* regex (`public class`, `def x(`, `const x`, `#include`), assignments and operators, indentation, versus links, timestamps, social-media phrases and long sentences. Comment lines are `NEUTRAL` so they can sit inside a block but never start or end one.

**`CodeFinder`** turns classified lines into blocks: consecutive `CODE` lines, bridging comments and a small gap of blank/neutral lines (a larger gap while a `{` is still open, tracked by brace depth), ended by a `PROSE` line. The block is cut from its first to its last code line. `best` picks the block with the most code lines; `detect` names the language by counting each language's *signature* regexes.

**`JavaWrapper`**: if the code already declares a type, leave it (the public type names the file: `Account.java`); otherwise hoist imports and wrap either in `public class Main { ... }` (when the first code line looks like a method) or in a `main` method (loose statements), dedenting first. `split` cuts code with several public classes into one file each.

**`GitHubLinks`**, **`CodeExtractor`** (description, then pinned comment, then uploader comments; description kept as fallback) and **`CodeRunner`** (one `--dump-json` per video, optionally `--write-comments`; writes `NN_Title/<file>`, `description.txt`, `github_links.txt`, `index.csv`).

**`ScreenReader`** and **`ScreenText`** (Beta, only when asked and only when the text has no code): ffmpeg takes a picture every few seconds, Tesseract reads each one as a table of words with positions, `ScreenText` turns the positions back into indentation and drops line numbers, `CodeFinder` picks out the code, and `merge` drops views whose lines were already seen. It compares with everything kept so far, not only the previous view, so slow scrolling loses nothing.

### 9.3 `convert`

**`FfmpegArgs.build`** is a pure switch on format: MP3 (`libmp3lame`), M4A (`aac`), MP4 (`libx264`, CRF 20/23/28, `yuv420p`, `+faststart`), WebM (`libvpx-vp9`, CRF 28/33/38, `libopus`). The paths come last, after `-i` and after the options, so a file name can never be read as an option.

**`FfmpegProgress`** reads ffmpeg's output as it runs: the `Duration:` banner line gives the length, `out_time_us=` lines (from `-progress pipe:1`) give position, and the percent is their ratio, capped at 99.9 until `progress=end`.

**`ConvertRunner`**: for each input, build the command, run it, delete the output if exit is non-zero or the file is empty, and map ffmpeg's error text to a plain sentence (`explain`: "no sound to extract", "damaged", "out of disk"). Cancelling deletes the half-written file.

---

## 10. Concurrency and thread model

| Thread | Created by | Does |
|---|---|---|
| HTTP request threads | Tomcat | controllers: validate, create jobs, list, answer |
| Job workers (virtual) | `JobManager`'s executor | one per scheduled job; block waiting for a slot, then run the runner |
| Process drainers / watchers (virtual) | `ProcessRunner`, `StreamingProcess` | read a program's output; poll `shouldStop` and kill the process tree |
| SSE streamers (virtual) | `JobsController.events` | one per open event stream |
| Janitor, cookie sweep (daemon platform threads) | their `start()` methods | periodic clean-up |

Shared state and how it is protected:

| State | Protection |
|---|---|
| the job map and every `Job` field | `JobManager.lock` (one monitor) |
| `Job.stopRequested` | `volatile`, read by the worker without the lock |
| event queues | `ConcurrentHashMap` + `CopyOnWriteArraySet` + thread-safe deques |
| rate-limit tables | `synchronized` methods |
| the disk | one folder per job; only that job's worker writes to it |

`maxConcurrent` jobs run at once (default 2); a third waits on the semaphore.

---

## 11. Security: where each protection lives

| Threat | Defence | Where |
|---|---|---|
| Fetching a non-YouTube or internal URL | strict host allow-list, rebuilt canonical URL | `YoutubeUrls` |
| Shell injection | no shell; arguments as a list; URL after `--`; ids and keys regex-checked | every runner, `YtDlpClient` |
| Option injection (`--exec`) | ids, language keys and paths cannot start an option, and are validated | `DownloadOptions`, `TranscriptRunner`, `FfmpegArgs` |
| Reading another visitor's jobs | owner-scoped lookups; foreign job = not found | `JobManager.find` |
| Path traversal / symlinks | lexical checks then `toRealPath` containment | `JobStorage.resolveFile` |
| Session id leaking | only its hash on disk and in links | `JobStorage.keyOf`, `DownloadLinks` |
| Forged or extended download links | HMAC-SHA256 over payload including expiry | `DownloadLinks` |
| Hostile file served inline | always `attachment` + `nosniff`; header injection removed | `ContentDispositions`, `FilesController` |
| Filling the disk | per-job size guard, per-visitor and total quotas, retention, space eviction | `SizeGuard`, `StorageQuota`, `Janitor` |
| Flooding / hammering | per-address rate limits; per-owner and total active jobs | `ClientLimits`, `JobManager.Limits` |
| Guessing the access code | constant-time compare; wrong guesses rate-limited | `AccessCode`, `AccessGate` |
| Cookie theft | filtered to YouTube/Google, owner-only file, expires, private per-job copy, never logged | `CookieFile`, `CookieStore`, `JobsConfig` |
| Spreadsheet formula injection from a video title | leading `= + - @` defused in CSV cells | `TranscriptIndex.cell` |
| Markdown/HTML injection from captions | escaped in MD and VTT output | `TranscriptRenderer` |

---

## 12. Testing: how to read the 4,900 lines of tests

The test packages mirror the main ones. The styles:

- **Pure tests** (most of `core`, `transcripts`, `code`, `convert`): call a function, assert the result. Fast, no setup. Example: `DownloadArgsTest` asserts exact argument lists.
- **Fake-executor tests** (`DownloadRunnerTest`, `TranscriptRunnerTest`, `CodeRunnerTest`, `ConvertTest`): a small class implementing `CommandExecutor` plays yt-dlp or ffmpeg from a script: "for this video, answer with this JSON; for that one, exit 1 with this error". These cover retries, blocks, cancel and caching by *behaviour*, not by mocking calls.
- **Time-controlled tests** (`JobManagerTest`, `JanitorTest`, `CookieStoreTest`): a movable `Clock` or a recording `Sleeper` replaces real time.
- **Filesystem tests** (`JobStorageTest`, `ZipStreamerTest`, `CookieStoreTest`): real temp directories, including hostile paths.
- **One Spring test** (`NextubeApplicationTests`): the whole context must start, which catches bean-wiring mistakes the unit tests cannot.
- **Live tests** (`DownloadRunnerLiveTest`, parts of `ProcessRunnerTest`): skipped unless the real tools are present.

A useful habit: when you add behaviour, copy the nearest existing test and change the script. The fakes are small on purpose.

---

## 13. Honest notes: quirks and things you might improve

These are real observations from reading the code, not hypotheticals.

1. **Convert retry can duplicate files.** `ConvertRunner.uniqueOutput` picks `name.mp3`, then `name (2).mp3` if taken. If a convert job is cancelled after some files finished and then retried, the finished files are converted again as `(2)`. A fix would be to record which inputs are done (as the transcript runner does with its `captions/` cache) and skip them.
2. **`JobSpec` would be cleaner than three optional fields.** `NewJob` has 9 components and four constructors; `DownloadJob` has 8 components and five. A `sealed interface JobSpec permits DownloadSpec, TranscriptSpec, CodeSpec, ConvertSpec` and one switch in `JobsConfig` would remove the constructor pile and make "a job has exactly one kind" true by construction instead of by convention.
3. **Retry logic is shared by two runners, not three.** `TranscriptRunner` and `CodeRunner` now call one `Retries.run` (with `Retries.Failure`, `Attempt` and `Outcome`, and `Sleeper` next to it in `dev.nextube.download`), covered by `RetriesTest`. `DownloadRunner` still has its own pass loop, because it retries whole yt-dlp passes rather than one video at a time.
4. **`JobsController` is long (389 lines).** The four `create*` methods share a shape (ids, cap, titles map, options, `NewJob`). A `JobFactory` class per type, called from a thin controller, would shrink it and make each type testable without MVC.
5. **Single instance, by design.** Jobs are in memory and a restart loses them; two instances would each see only their own jobs, and the signed-link secret must be shared if links are to work across instances. This is the cost of having no database.
6. **`Janitor` measures folders by walking them.** `DiskUsage.bytesIn` walks the tree every time (quota checks, size guard every 2 s, janitor). Fine at this scale; with many large jobs a cached counter would be cheaper.
7. **`InspectService` is blocking.** An inspect call holds a request thread for up to the yt-dlp timeout (60 s). Acceptable for the expected traffic; the per-address inspect rate limit is what protects it.
8. **The access code travels in the URL for the event stream.** Unavoidable with `EventSource`, but it can appear in proxy logs; treat the code as a rotatable password.

---

## 14. Where to start reading, in order

1. `core/ReasonCode` and `core/NextubeException` (the vocabulary).
2. `core/YoutubeUrls` and `core/DownloadOptions` (inputs are validated here).
3. `core/DownloadArgs` and `core/ProgressLine` (the yt-dlp contract).
4. `process/StreamingProcess` (how a process is run and killed).
5. `download/DownloadRunner` (one complete runner).
6. `jobs/JobManager` (state machine and locking), then `jobs/JobsConfig` and `jobs/JobsController`.
7. `storage/JobStorage` and `storage/DownloadLinks` (how results leave safely).
8. Pick one of `transcripts/`, `code/`, `convert/` and read its runner plus the test beside it.

If you read only three files to understand the design, read **`JobManager`**, **`JobStorage`** and **`TranscriptRunner`**: together they show the concurrency model, the security boundary, and the way a feature is built on top of both.
