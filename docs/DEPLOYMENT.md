# Deploying Nextube

Nextube has two parts that are deployed separately:

| Part | Where | Why |
|---|---|---|
| Frontend (the Vite app in `src/`) | Vercel | It builds to static files |
| Backend (`server/`, Java and Spring Boot) | A host that runs containers | It starts yt-dlp, ffmpeg and Deno, runs for minutes at a time and writes to disk. Vercel cannot do that |

The browser only ever talks to the Vercel address. A rewrite in `vercel.json` forwards `/api/...` to the backend, so there is no cross-site traffic and no CORS to configure.

## Read this first: what a public deployment can and cannot do yet

1. **There is no way to get the downloaded files out of the server.** Downloads are written to the backend's disk (`/data/library`). The endpoints that list files, serve them and build ZIPs are not built yet (see `BACKEND.md`). A deployed instance can fetch media, but you cannot collect it. Today the app is fully useful only when you run both parts on your own computer.
2. **There are no accounts, by design.** The app is open to everyone. Each browser gets an anonymous id and sees only its own jobs, and there are limits on downloads per visitor and per server, and on requests per address (see "Access model" in `BACKEND.md`). That limits the damage one visitor can do, but it is not authentication: anyone can still use your server's bandwidth up to those limits. Per-address limits also need the setting described below, or every visitor behind Vercel counts as one address. Clean-up of old files and per-visitor disk limits are not built yet, so the disk fills up over time.
3. **YouTube often blocks cloud servers.** Requests from data-centre addresses commonly fail with "not a bot" or HTTP 429. The cookies upload and per-job proxy are not built yet. A deployment may work for a while and then stop. Your own computer rarely has this problem.
4. **Jobs live in memory.** They are lost whenever the backend restarts, until the PostgreSQL job table exists.
5. **Disk is temporary unless you attach a volume** at `/data`. Without one, restarting the container deletes everything it downloaded.

## 1. Backend

Build and try the container on your own computer first (needs Docker):

```bash
docker build -t nextube-server server
docker run --rm -p 8080:8080 -v nextube-data:/data nextube-server
curl http://localhost:8080/api/system/status
```

The status should show `ytDlpReady` and `ffmpegReady` as true. Then deploy the same image to any container host (Fly.io, Railway, Render, a VPS). Give it:

- about 1 GB of memory or more (the JVM and ffmpeg together),
- a persistent volume mounted at `/data`,
- a public HTTPS address.

The image is built from `server/Dockerfile`. It installs yt-dlp and Deno as the newest releases at build time. YouTube changes often, so rebuild and redeploy now and then to keep yt-dlp current.

| Variable | Default | Meaning |
|---|---|---|
| `PORT` | 8080 | HTTP port; hosts that set it are picked up automatically |
| `NEXTUBE_DATA_DIR` | `./data` (`/data` in the image) | Downloads (`library/`) and the already-downloaded lists (`archive/`) |
| `NEXTUBE_CORS_ORIGINS` | empty | Only for the direct-call option below |
| `NEXTUBE_TRUST_FORWARDED_FOR` | `false` | Set to `true` when the backend sits behind Vercel or another proxy you control, so the per-address limits count each visitor instead of the proxy. Never set it if clients can reach the backend directly: they could send any address and slip past the limit |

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
4. Look on the backend: the file appears under `/data/library/`.

Vercel proxies the live event stream as long as the backend keeps sending data at least every 120 seconds. The server sends a ping every 15 seconds, so this should hold, but it is worth watching in step 3.

## If the live progress stalls on Vercel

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
