# Deploying Nextube

Nextube has two parts that are deployed separately:

| Part | Where | Why |
|---|---|---|
| Frontend (the Vite app in `src/`) | Vercel | It builds to static files |
| Backend (`server/`, Java and Spring Boot) | A host that runs containers | It starts yt-dlp, ffmpeg and Deno, runs for minutes at a time and writes to disk. Vercel cannot do that |

The browser only ever talks to the Vercel address. A rewrite in `vercel.json` forwards `/api/...` to the backend, so there is no cross-site traffic and no CORS to configure.

## Read this first: what a public deployment can and cannot do

1. **Results are delivered, then deleted.** Finished downloads appear in the Queue screen's Files panel with a download link for each file and one for everything as a ZIP. Links work for 10 minutes and the panel renews them. Each visitor's files are kept apart (see "Files" in `BACKEND.md`) and are deleted 24 hours after the job finishes, or sooner when the disk is full.
2. **There are no accounts, by design.** Unless you set an access code (below), the app is open to everyone. Each browser gets an anonymous id and sees only its own jobs and files. Limits keep one visitor from using up the server: 3 unfinished downloads each, 100 videos, 1 GiB per file and 2 GiB per job, 3 GiB of stored files each and 20 GiB overall, and per address 30 link lookups and 10 new jobs a minute. This is damage limitation, not authentication: anyone can still use your bandwidth up to those limits. The per-address limits also need `NEXTUBE_TRUST_FORWARDED_FOR=true` behind Vercel (below), or every visitor counts as one address.
3. **YouTube often blocks cloud servers.** Requests from data-centre addresses commonly fail with "not a bot" or HTTP 429. Two things help: the cookies upload (Settings), which also covers the link preview, and the operator setting `NEXTUBE_PROXY`, which sends every yt-dlp call out through another address. A deployment may still work for a while and then stop. Your own computer or home connection rarely has this problem, which is why "Where to run the backend" below starts there.
4. **Jobs live in memory, by design** (see "Decisions" in `BACKEND.md`). After a restart or deploy the queue is empty, downloads in progress stop, and earlier results can no longer be reached. Run one backend instance only; two would each have their own queue.
5. **A persistent volume is not needed.** Files are only useful for 24 hours and cannot be reached after a restart anyway. If you do mount a volume, the clean-up still removes leftovers 15 minutes after a restart and keeps the total within the limits above. Make sure the disk is larger than `NEXTUBE_MAX_TOTAL_BYTES`, or it can fill before the cap is reached.
6. **You are the host of what people download.** An open service that fetches YouTube videos for strangers raises questions about YouTube's terms and about copyright, and the files sit on your disk, even if only for a day. I am not a lawyer; check the rules that apply to you before you publish the address.

## 1. Backend

Build and try the container on your own computer first (needs Docker):

```bash
docker build -t nextube-server server
docker run --rm --init -p 8080:8080 nextube-server
curl http://localhost:8080/api/system/status
```

Or with Docker Compose from the repository root, which also sets the usual variables (put `NEXTUBE_DOWNLOAD_SECRET=...` in a `.env` file next to `docker-compose.yml`):

```bash
docker compose up --build
```

`bash scripts/smoke-container.sh nextube-server` does the whole check for you: it starts the image, waits until it is healthy, and fails if yt-dlp, ffmpeg, Deno or Tesseract is not ready, if the API does not answer in its documented shape, or if the cookies endpoint is missing. The CI job runs the same script. Use `--init` (or `init: true` in Compose) so child processes of yt-dlp and ffmpeg are always reaped.

If the build stops at a `curl` step with **exit code 92** (or 35, 56), the download from GitHub was cut off by your network (Docker Desktop, a VPN or a proxy). The Dockerfile already retries over HTTP/1.1; if it still fails, turn the VPN off, run `docker build` again (earlier layers are cached), or build on another network. Exit code 6 or 7 means GitHub cannot be reached at all.

To pin yt-dlp (for example to go back after a bad release), build with `docker build --build-arg YTDLP_VERSION=2026.01.01 -t nextube-server server`; the default is the newest release.

The status should show `ytDlpReady`, `ffmpegReady`, `denoReady` and `tesseractReady` as true (yt-dlp needs Deno for YouTube; Tesseract is only for finding code on screen; the Docker image installs both). Then deploy the same image to any container host (Fly.io, Railway, Render, a VPS). Give it:

- about 1 GB of memory or more (the JVM and ffmpeg together),
- enough disk at `/data`: at least `NEXTUBE_MAX_TOTAL_BYTES` (20 GiB by default) plus a few GB of room for merges. It does not need to survive restarts,
- a public HTTPS address.

The image is built from `server/Dockerfile`. It installs yt-dlp and Deno as the newest releases at build time. YouTube changes often, so rebuild and redeploy now and then to keep yt-dlp current.

| Variable | Default | Meaning |
|---|---|---|
| `PORT` | 8080 | HTTP port; hosts that set it are picked up automatically |
| `NEXTUBE_DATA_DIR` | `./data` (`/data` in the image) | Downloads (`library/`) and the already-downloaded lists (`archive/`) |
| `NEXTUBE_CORS_ORIGINS` | empty | Only for the direct-call option below |
| `NEXTUBE_DOWNLOAD_SECRET` | random at start-up | At least 16 characters; signs the download links. Leave empty for one server (links last 10 minutes and just stop working after a restart); set it if you ever run more than one backend |
| `NEXTUBE_RETENTION_HOURS` | 24 | How long finished jobs and their files are kept |
| `NEXTUBE_MAX_SESSION_BYTES` | 3221225472 (3 GiB) | Stored files per visitor |
| `NEXTUBE_MAX_TOTAL_BYTES` | 21474836480 (20 GiB) | Stored files overall; the oldest finished jobs are deleted past this. Set it below the size of your volume |
| `NEXTUBE_MAX_ACTIVE_PER_VISITOR` | 3 | Unfinished downloads per visitor |
| `NEXTUBE_MAX_ACTIVE_TOTAL` | 100 | Unfinished downloads on the server |
| `NEXTUBE_MAX_ITEMS_PER_JOB` | 100 | Videos one download may fetch |
| `NEXTUBE_MAX_FILE_SIZE_BYTES` | 1073741824 (1 GiB) | One file |
| `NEXTUBE_MAX_DURATION_SECONDS` | 14400 (4 h) | One video; live streams are skipped |
| `NEXTUBE_MAX_JOB_BYTES` | 2147483648 (2 GiB) | Everything one job writes |
| `NEXTUBE_PROXY` | empty (none) | A proxy for every yt-dlp call, such as `http://user:pass@host:port` or `socks5://host:1080`. For when YouTube blocks the server's own address. Restart after changing it |
| `NEXTUBE_ACCESS_CODE` | empty (open) | Closes the site: every API call needs this code, and the page asks for it first. See "Closing the site" below |
| `NEXTUBE_TRUST_FORWARDED_FOR` | `false` | Set to `true` when the backend sits behind Vercel or another proxy you control, so the per-address limits count each visitor instead of the proxy. Never set it if clients can reach the backend directly: they could send any address and slip past the limit. A Cloudflare Tunnel address counts as direct: Cloudflare keeps the address a visitor makes up and only adds the real one after it (tested), so leave it `false` there. All visitors then share one limit |

## Where to run the backend

The frontend is a static site, so Vercel is fine for it. The backend is the part YouTube judges by its network address, so where it runs matters more than which company hosts it.

| Option | YouTube blocking | Cost and effort | Good for |
|---|---|---|---|
| **Your own computer or a home server**, reached through a Cloudflare Tunnel | Lowest: a home address is rarely blocked | Free; the machine must stay on, and your upload speed is the limit | Trying it with other people, a small private group |
| **A cloud container host or VPS** (Fly.io, Railway, Render, a VPS) | Highest: data-centre addresses are often refused with "not a bot" or HTTP 429 | A few dollars a month; easiest to keep running | A closed site (access code) used by people you know, ideally with `NEXTUBE_PROXY` set to a residential or rotating proxy you pay for |
| **Cloud host + proxy** | Depends on the proxy; the proxy's own rules and price apply | Proxy fee on top; traffic goes through it | Anything public-facing that must stay up |

Whichever you choose, set `NEXTUBE_DOWNLOAD_SECRET`, set `NEXTUBE_TRUST_FORWARDED_FOR=true` only when nobody can reach the backend except through Vercel (not with a tunnel, whose own address is public), and consider `NEXTUBE_ACCESS_CODE` before publishing the address.

**Home computer plus a Cloudflare Tunnel (a first deployment worth trying).** The tunnel gives your local backend a public HTTPS address without opening a port on your router.

1. Run the backend: `docker compose up --build -d`. Check it with `curl http://localhost:8080/api/system/status`.
2. Install `cloudflared` (Cloudflare's tunnel program) and, for a quick test, run `cloudflared tunnel --url http://localhost:8080`. It prints a temporary `https://....trycloudflare.com` address. That address changes every time, so it is for testing only; a permanent address needs a free Cloudflare account and a domain you own (see Cloudflare's "Create a tunnel" guide). **Two limits to expect:** these quick tunnels do not pass on live events, so the progress bar stays at 0% until the job is finished and then jumps to 100% (tested; reload the page to see where it is), and Cloudflare limits uploads to 100 MB on its free plan. Judge the live progress on the permanent address, not on the quick one.
3. Put that address in the `destination` of the rewrite in `vercel.json` (section 2), deploy the frontend, then run the live check against the public site with `--server https://your-site` (add `--skip events` while you use a quick tunnel).
4. Keep the computer awake and Docker running; if it restarts, the queue is empty (see "Read this first").

Use short videos you have the right to download while testing, and read the legal note at the top before you share the address with anyone.

## 2. Point Vercel at the backend

Open `vercel.json` and replace `YOUR-BACKEND-HOST` with the backend's address, keeping `https://` and `/api/:path*`:

```json
"destination": "https://nextube-api.example.com/api/:path*"
```

Vercel does not read environment variables inside `vercel.json`, so this address is written into the file and committed.

## 3. Frontend on Vercel

1. In Vercel choose **Add New, Project** and import the repository.
2. Leave the root directory as the repository root. The framework is detected as Vite and `vercel.json` sets the install and build commands (`pnpm install --frozen-lockfile`, `pnpm build`, output `dist`).
3. Add no environment variables, then deploy.

Add these two entries to the root `package.json` so the build uses the same tools you use locally. Vite needs Node 22.12 or newer:

```json
"packageManager": "pnpm@10.34.3",
"engines": { "node": ">=22.12" }
```

The site is marked `noindex` (`.figma/make/site.json`), so search engines are told to skip it.

## 4. Check it

1. Open the Vercel address and the browser developer tools (Network tab).
2. Paste a playlist link on the Download screen. `POST /api/inspect` should answer 200 with the playlist.
3. Add a small audio-only job. On the Queue screen the progress should move. In the Network tab the `events` request stays open and shows events arriving.
4. When the job completes, click **Files** on its card: the file should be listed with a Download link. Also try **Download all as ZIP** on a job with two or more files, and **Delete**, which removes the job and its files.
5. Look on the backend: the file appears under `/data/sessions/<long hash>/<job id>/files/`.
6. Cookies (needs a real cookies.txt exported from a browser signed in to YouTube, ideally a secondary account). In Settings choose **Upload cookies.txt**: the status should change to Loaded with a cookie count and an expiry about 24 hours away. Then download an age-restricted video: the job log should say "Using your uploaded cookies" and the download should succeed where it failed with `age_restricted` before. Afterwards check that `/data/cookies/` holds one file for your session, that no `cookies.txt` is left inside the job folder, and that **Delete cookies** removes the file. Cookies set to expire (`NEXTUBE_COOKIES_TTL_HOURS`) disappear on their own.
7. Transcripts. Open Transcripts, paste a playlist link with 3 or 4 videos that include one with only automatic captions and one without any captions, keep MD and SRT, and press **Add to queue**. When the job finishes, open its files: there should be one `.md` and one `.srt` per video that has captions, a combined `... - all transcripts.md`, and `index.csv` with a status for every video (`ok`, `no_transcript`, ...). Open an automatic-caption transcript: each sentence should appear once, not two or three times (this is the part only a real file can confirm). Then add a playlist of 30 or more videos and check that it slows down politely and, if YouTube refuses, ends with the remaining videos `skipped` instead of hammering it.
8. Code extractor. Open Code Extractor, paste a playlist from a programming channel whose descriptions contain code (a few videos), keep Auto-detect and comment search on, and press **Add to queue**. When the job finishes, open its files: each video should have a folder like `01_Title/` with a code file (or `description.txt`), `github_links.txt` where the description linked a repository, and `index.csv` shows where each piece of code came from. Check that the code file holds only code (no "subscribe", timestamps or social links) and that Java snippets compile. Then turn comment search off and confirm the job finishes faster.
9. Convert. Finish any download that holds a video (one short video is enough), open Convert, choose that job, tick the file and convert it to MP3. The new job should show progress moving, and its files should hold `<name>.mp3` that plays and has the right length. Then convert the same video to MP4 (balanced) and WebM (expect it to be slow: that is VP9), and try a video that has no sound to MP3 to see the "has no sound to extract" message. Check that cancelling a running conversion leaves no half-written file.

Vercel proxies the live event stream as long as the backend keeps sending data at least every 120 seconds. The server sends a ping every 15 seconds, so this should hold, but it is worth watching in step 3.

## Continuous checks (GitHub Actions)

Two workflows are in `.github/workflows/` and work as soon as the repository is on GitHub:

| Workflow | When | What it does |
|---|---|---|
| `ci.yml` | every push to the main branch and every pull request | Backend: `mvn verify` on Java 21. Frontend: `pnpm install --frozen-lockfile`, `pnpm check:lib`, `pnpm build` on Node 22. Container: builds the image and runs `scripts/smoke-container.sh` |
| `ytdlp-weekly.yml` | Mondays, and by hand | Rebuilds the image with the newest yt-dlp and Deno (no cache), runs the container smoke test, then `scripts/smoke-ytdlp.sh`, which reads one public video. If YouTube refuses the GitHub runner (common) it is a warning, not a failure; any other error fails the run |

A red weekly run means "look at yt-dlp": check its release notes, redeploy a rebuilt image, or pin an older version with `YTDLP_VERSION`. These checks do not replace the real checks in section 4, which need real YouTube traffic from your own network.

## Closing the site (access code)

By default anyone who finds the address can use the site and spend your bandwidth, disk and YouTube goodwill. If you only want some people (friends, a class, a team) to use it, set `NEXTUBE_ACCESS_CODE` on the backend to a long random value (20 or more characters) and give that value to those people. Nothing else changes: still no accounts, and each person still sees only their own jobs.

- **What happens:** the page asks for the code before anything else and remembers it in that browser. Every API call carries it in the `X-Nextube-Access` header. The live progress stream cannot send headers, so for that one address the code travels in the URL (`?access=`); this means it can show up in the logs of a proxy in front of the server, so treat the code as a password you can change, not a secret that must never leak.
- **What is not covered:** `/api/files/...` download links (each is signed and expires after 10 minutes, and a browser cannot add a header to a link), `/api/access` (the page asks it whether a code is needed) and `/actuator/health`.
- **Wrong guesses:** a wrong code counts against the visitor's address, and after 10 wrong codes in a minute (`nextube.limits.access-failures-per-minute`) that address gets "too many requests". While `NEXTUBE_TRUST_FORWARDED_FOR` is `false` behind a proxy or tunnel, all visitors count as one address, so ten wrong codes make everyone wait for that minute. That is the safe side: setting it to `true` where visitors can reach the backend directly lets them guess without a limit. A long random code is the real protection.
- **Changing it:** set a new value and restart. Everyone is asked for the new code on their next call; their jobs are not affected.
- **Check it:** `bash scripts/smoke-container.sh nextube-server` starts a second copy with a code and checks that a call without it gets `401 access_required`, with it works, and `/api/access` reports `granted` correctly.

This is a shared password, not a login: it keeps strangers out, but anyone you give it to can pass it on.

## Security headers (Vercel)

`vercel.json` sends a Content-Security-Policy, HSTS, `X-Frame-Options: DENY`, `nosniff`, a referrer policy and a permissions policy with every page. The policy lets the page load only its own files (the fonts are bundled, so no font host is contacted), and YouTube thumbnails (`*.ytimg.com`), and lets it talk only to its own site (the `/api` rewrite), so a script injected into the page cannot send data anywhere else.

- The one inline script in `index.html` (it applies the saved theme before first paint) is allowed by its hash. If you edit that script, run `pnpm build && pnpm check:csp`; it prints the new hash to paste into `script-src`. CI runs the same check.
- If you add a new outside source (another font host, another image site), add it to the matching directive, or the browser will block it silently. The page loads no photos from other sites; the landing page photo is a file in the project, and `pnpm check:csp` fails if an Unsplash image or a Google font link reappears.
- The headers apply to pages served by Vercel. If you serve the frontend elsewhere, set the same headers there.

## If the live progress stalls, or large uploads are cut off, on Vercel

A file that someone uploads to convert also travels through the rewrite, and a proxy may refuse or cut off a large one. Try it with a file of the size you expect.

Call the backend directly instead of through the rewrite:

1. On Vercel set `VITE_API_URL` to the backend address (for example `https://nextube-api.example.com`, no trailing slash) and redeploy. Variables starting with `VITE_` are written into the site, so never put a secret in one.
2. On the backend set `NEXTUBE_CORS_ORIGINS` to the Vercel address (for example `https://nextube.vercel.app`). Several origins can be separated with commas.

The `/api` rewrite then goes unused.

## Local development, for comparison

```bash
cd server && mvn spring-boot:run     # backend on :8080
pnpm dev                              # frontend on :8443; the Vite proxy forwards /api
```

`NEXTUBE_API_URL` changes where the Vite proxy sends `/api` (default `http://127.0.0.1:8080`).


## Live check: test a running server end to end

`scripts/live-check.mjs` drives a **running** server over real HTTP, against real YouTube, and prints a PASS / FAIL / WARN / SKIP line per step. It covers: tools ready, the access gate, inspecting a video and a playlist, downloading audio, the file list and signed links, whole-file and **range** downloads, a tampered link, the **ZIP**, the live events stream, **convert**, **transcripts**, the **code extractor**, that another browser cannot see the job, and cleanup (it deletes what it made).

```powershell
# start the server first (docker run ... or mvn spring-boot:run), then:
# run it from the repository root (the folder that contains `scripts`), not from `server`
node scripts/live-check.mjs --playlist "https://www.youtube.com/playlist?list=LIST_ID"
# or give a single video as well:  --video "https://www.youtube.com/watch?v=VIDEO_ID"
# with only --playlist, the first video of the playlist is used for the single-video steps
# a closed site:   add  --access YOUR-CODE
# another server:  add  --server https://your-host      (or set NEXTUBE_URL)
# skip steps:      --skip playlist,convert,transcript,code,events
```

Use a short video with captions that you have the right to download, and a playlist of two or three short videos. Replace `LIST_ID` and `VIDEO_ID` with real values; the script stops with a message if a placeholder is left in. The exit code is 1 when anything failed, so it also works as a deploy gate. A video with no code in it gives a WARN for the code extractor, not a failure. When something fails, the report includes the job's failure reason, its suggested fix and its last log lines; paste the whole output when asking for help.

The script itself is tested by `pnpm check:livecheck` (also run in CI), which runs it against a fake server that can be made to misbehave, so a check that passes is known to be able to fail.

## Troubleshooting: "YouTube is temporarily blocking our requests"

YouTube throttles addresses that make many requests quickly, and blocks many cloud hosts outright.

- Wait 15 to 60 minutes; a rate limit lifts by itself. Playlists and channels now pause 3 to 8 seconds between videos.
- Upload a `cookies.txt` in Settings (a secondary Google account is safer). Cookies are used for downloads, transcripts, code extraction **and the link preview**.
- Set `NEXTUBE_PROXY` (for example `socks5://host:1080`) so every yt-dlp call leaves through another address. Restart the server after changing it.
- Rebuild the image when yt-dlp publishes a fix; the weekly workflow tells you when one exists.
