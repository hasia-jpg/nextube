#!/usr/bin/env node
// A one-command check of a RUNNING Nextube server, over real HTTP, against real YouTube.
//
//   node scripts/live-check.mjs --video "https://www.youtube.com/watch?v=..." [options]
//
// Options (or the matching environment variable):
//   --server  URL    where the server is            (NEXTUBE_URL,     default http://localhost:8080)
//   --video   URL    one short video with captions  (LIVE_VIDEO)      give this or --playlist
//   --playlist URL   a short playlist, 2-3 videos   (LIVE_PLAYLIST)   optional; if no --video, its first video is used
//   --access  CODE   the site's access code         (NEXTUBE_ACCESS_CODE) when the site is closed
//   --timeout SEC    how long to wait for each job  (default 300)
//   --skip    a,b    skip steps: playlist, convert, transcript, code, events
//
// Use short videos you have the right to download. It downloads the audio only, then converts, fetches
// transcripts, runs the code extractor, tests file/ZIP/range downloads and privacy, and deletes what it
// made. Every step prints PASS, FAIL, WARN or SKIP; the exit code is 1 when anything FAILED.
import { randomUUID } from 'node:crypto';
import { parseArgs } from 'node:util';

const { values: args } = parseArgs({
  options: {
    server: { type: 'string' },
    video: { type: 'string' },
    playlist: { type: 'string' },
    access: { type: 'string' },
    timeout: { type: 'string' },
    skip: { type: 'string' },
  },
});

const SERVER = (args.server ?? process.env.NEXTUBE_URL ?? 'http://localhost:8080').replace(/\/+$/, '');
let VIDEO = args.video ?? process.env.LIVE_VIDEO;
const PLAYLIST = args.playlist ?? process.env.LIVE_PLAYLIST;
const ACCESS = args.access ?? process.env.NEXTUBE_ACCESS_CODE ?? '';
/** Node on Windows can crash when it exits while a finished request is still closing, so give that a moment. */
async function exit(code) {
  await new Promise((done) => setTimeout(done, 100));
  process.exit(code);
}
const TIMEOUT_MS = (Number(args.timeout ?? process.env.LIVE_TIMEOUT) || 300) * 1000;
const SKIP = new Set((args.skip ?? '').split(',').map((s) => s.trim()).filter(Boolean));

if (!VIDEO && !PLAYLIST) {
  console.error('Give a short video (--video) or a playlist (--playlist) to test with, for example:\n  node scripts/live-check.mjs --video "https://www.youtube.com/watch?v=VIDEO_ID"\n  node scripts/live-check.mjs --playlist "https://www.youtube.com/playlist?list=LIST_ID"');
  process.exit(2);
}
for (const [flag, value] of [['--video', VIDEO], ['--playlist', PLAYLIST]]) {
  if (value && (value.includes('...') || /PASTE|VIDEO_ID|LIST_ID/.test(value))) {
    console.error(`The ${flag} link is still a placeholder (${value}). Replace it with a real YouTube link.`);
    process.exit(2);
  }
}

const SESSION = randomUUID();
const results = [];
const created = []; // job ids to delete at the end

function record(status, name, detail = '') {
  results.push({ status, name, detail });
  const mark = { PASS: 'PASS', FAIL: 'FAIL', WARN: 'WARN', SKIP: 'SKIP' }[status];
  console.log(`${mark}  ${name}${detail ? `\n        ${String(detail).split('\n').join('\n        ')}` : ''}`);
}

/** Runs one step; an exception is a FAIL, never a crash. */
async function step(name, fn) {
  try {
    const out = await fn();
    if (out && out.warn) record('WARN', name, out.warn);
    else record('PASS', name, out && out.note ? out.note : '');
    return out;
  } catch (e) {
    record('FAIL', name, e instanceof Error ? e.message : String(e));
    return null;
  }
}

function skip(name, why) {
  record('SKIP', name, why);
}

function check(condition, message) {
  if (!condition) throw new Error(message);
}

async function api(path, { method = 'GET', body, headers = {}, session = SESSION, access = ACCESS, raw = false } = {}) {
  const h = { 'X-Nextube-Session': session, ...headers };
  if (access) h['X-Nextube-Access'] = access;
  if (body !== undefined) h['Content-Type'] = 'application/json';
  const response = await fetch(SERVER + path, { method, headers: h, body: body === undefined ? undefined : JSON.stringify(body), redirect: 'manual' });
  if (raw) return response;
  const text = await response.text();
  let json = null;
  try {
    json = text ? JSON.parse(text) : null;
  } catch {
    // not JSON
  }
  if (!response.ok) {
    const why = json?.code ? `${json.code}: ${json.message ?? ''}` : text.slice(0, 200);
    const error = new Error(`${method} ${path} -> HTTP ${response.status} ${why}`);
    error.status = response.status;
    error.code = json?.code;
    throw error;
  }
  return json;
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const TERMINAL = new Set(['completed', 'failed', 'cancelled']);

/** Starts a job and waits for it to finish; returns the final job. */
async function runJob(payload) {
  const job = await api('/api/jobs', { method: 'POST', body: payload });
  created.push(job.id);
  const deadline = Date.now() + TIMEOUT_MS;
  let current = job;
  while (!TERMINAL.has(current.state)) {
    if (Date.now() > deadline) throw new Error(`still "${current.state}" at ${Math.round(current.progress)}% after ${TIMEOUT_MS / 1000}s`);
    await sleep(2000);
    current = await api(`/api/jobs/${encodeURIComponent(job.id)}`);
  }
  return current;
}

function explainFailure(job) {
  const logs = (job.logs ?? []).slice(-12).join('\n');
  return `state ${job.state}; reason: ${job.failureReason ?? '(none)'}; fix: ${job.failureFix ?? '(none)'}\nlast log lines:\n${logs}`;
}

// ------------------------------------------------------------------------------------------------------
console.log(`Nextube live check\n  server:  ${SERVER}\n  video:   ${VIDEO ?? '(first video of the playlist)'}\n  playlist:${PLAYLIST ? ' ' + PLAYLIST : ' (none)'}\n  access:  ${ACCESS ? 'code given' : 'none'}\n`);

// 1. the server is up and its tools are ready
const status = await step('Server reachable and tools ready', async () => {
  const s = await api('/api/system/status').catch((e) => {
    if (e.code === 'access_required') {
      throw new Error(ACCESS ? 'the access code was refused; check it' : 'the site is closed and needs an access code; pass --access CODE');
    }
    throw e;
  });
  check(s.ytDlpReady, 'yt-dlp is not ready');
  check(s.ffmpegReady, 'ffmpeg is not ready');
  return { note: `yt-dlp ${s.ytDlpVersion}, ffmpeg ${s.ffmpegVersion}, deno ${s.denoReady ? s.denoVersion : 'missing (some videos may fail)'}`, ...(s.denoReady ? {} : { warn: 'Deno is missing; YouTube may refuse some videos.' }) };
});
if (!status) {
  console.log('\nThe server could not be used (see above), so nothing else was tried.');
  await exit(1);
}

// 2. the access gate
const gate = await step('Access gate behaves', async () => {
  const s = await api('/api/access', { access: '' });
  if (!s.required) return { note: 'site is open (no access code set)' };
  const refused = await api('/api/jobs', { access: '' }).then(() => false, (e) => e.status === 401 && e.code === 'access_required');
  check(refused, 'a call without the code was not refused with 401 access_required');
  const wrong = await api('/api/access', { access: 'definitely-not-the-code' });
  check(wrong.granted === false, 'a wrong code was accepted');
  check(ACCESS, 'the site needs an access code; pass --access CODE');
  const right = await api('/api/access');
  check(right.granted === true, 'the given access code was not accepted');
  return { note: 'closed site: refuses without the code, accepts the right one' };
});
if (gate === null && !ACCESS) {
  console.log('\nThe site is closed and no access code was given, so nothing else was tried.');
  await exit(1);
}

// 3a. no video given: use the first video of the playlist
if (!VIDEO) {
  await step('Pick the first video of the playlist', async () => {
    const p = await api('/api/inspect', { method: 'POST', body: { url: PLAYLIST } });
    check(p.items?.length >= 1 && p.items[0].id, 'the playlist has no videos');
    VIDEO = `https://www.youtube.com/watch?v=${p.items[0].id}`;
    return { note: `"${p.items[0].title}" (${VIDEO}); a long video makes the download step slow, so prefer a short playlist` };
  });
}

// 3. inspect a video
let info = null;
await step('Inspect a video link', async () => {
  check(VIDEO, 'no video to test with');
  info = await api('/api/inspect', { method: 'POST', body: { url: VIDEO, includeShorts: false, includeLive: false } });
  check(info.kind === 'video', `expected kind "video", got "${info.kind}"`);
  check(info.title, 'no title returned');
  check(info.items?.length === 1 && info.items[0].id, 'no video id returned');
  return { note: `"${info.title}"` };
});
const videoId = info?.items?.[0]?.id;

// 4. inspect a playlist (optional)
if (PLAYLIST && !SKIP.has('playlist')) {
  await step('Inspect a playlist link', async () => {
    const p = await api('/api/inspect', { method: 'POST', body: { url: PLAYLIST } });
    check(p.kind === 'playlist' || p.kind === 'channel', `expected a playlist, got "${p.kind}"`);
    check(p.itemCount >= 1 && p.items.length === p.itemCount, 'item count does not match the list');
    return { note: `"${p.title}", ${p.itemCount} videos${p.truncated ? ' (truncated)' : ''}` };
  });
} else {
  skip('Inspect a playlist link', PLAYLIST ? 'skipped by --skip' : 'no --playlist given');
}

// 5. download the audio of the video
let download = null;
let files = null;
if (info) {
  await step('Download audio (MP3)', async () => {
    download = await runJob({ type: 'download', url: info.url || VIDEO, title: info.title, thumbnail: info.thumbnail || undefined, options: { audioOnly: true, audioFormat: 'mp3', quality: 'best', retryPasses: 2 } });
    check(download.state === 'completed', explainFailure(download));
    return { note: `completed in ${download.finishedAt ?? '?'}` };
  });
} else {
  skip('Download audio (MP3)', 'the video could not be inspected');
}

// 6-8. the finished files
if (download?.state === 'completed') {
  await step('Job lists its files with signed links', async () => {
    files = await api(`/api/jobs/${encodeURIComponent(download.id)}/files`);
    check(files.files.length >= 1, 'no files listed');
    check(files.files.every((f) => f.size > 0), 'a listed file is empty');
    check(files.zipUrl, 'no ZIP link');
    check(files.totalSize === files.files.reduce((n, f) => n + f.size, 0), 'totalSize does not add up');
    return { note: files.files.map((f) => `${f.name} (${f.size} bytes)`).join(', ') };
  });

  if (files?.files?.length) {
    const file = files.files[0];
    await step('File downloads whole, with the right size and a download name', async () => {
      const r = await fetch(SERVER + file.url);
      check(r.status === 200, `HTTP ${r.status}`);
      const bytes = Buffer.from(await r.arrayBuffer());
      check(bytes.length === file.size, `got ${bytes.length} bytes, expected ${file.size}`);
      check(/attachment/i.test(r.headers.get('content-disposition') ?? ''), 'no attachment Content-Disposition header');
      check(bytes.length > 1000, 'the file is suspiciously small');
    });

    await step('File supports range requests (resume / seek)', async () => {
      const r = await fetch(SERVER + file.url, { headers: { Range: 'bytes=0-99' } });
      check(r.status === 206, `expected HTTP 206, got ${r.status}`);
      const part = Buffer.from(await r.arrayBuffer());
      check(part.length === 100, `expected 100 bytes, got ${part.length}`);
      check(/^bytes 0-99\//.test(r.headers.get('content-range') ?? ''), `bad Content-Range: ${r.headers.get('content-range')}`);
      const tail = await fetch(SERVER + file.url, { headers: { Range: 'bytes=-50' } });
      check(tail.status === 206 && (await tail.arrayBuffer()).byteLength === 50, 'a suffix range did not return the last 50 bytes');
    });

    await step('Tampered link is refused', async () => {
      const bad = file.url.slice(0, -2) + (file.url.endsWith('aa') ? 'bb' : 'aa');
      const r = await fetch(SERVER + bad);
      check(r.status >= 400 && r.status < 500, `a tampered link returned HTTP ${r.status}`);
    });

    await step('ZIP downloads and is a real ZIP', async () => {
      const r = await fetch(SERVER + files.zipUrl);
      check(r.status === 200, `HTTP ${r.status}`);
      const bytes = Buffer.from(await r.arrayBuffer());
      check(bytes.length > 100, 'the ZIP is empty');
      check(bytes[0] === 0x50 && bytes[1] === 0x4b, 'does not start with PK');
      check(bytes.includes(Buffer.from(file.name)), 'the ZIP does not mention the file name');
    });
  }

  // 9. live events
  if (!SKIP.has('events')) {
    await step('Live events stream starts with a snapshot', async () => {
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), 15000);
      try {
        const query = `session=${encodeURIComponent(SESSION)}${ACCESS ? `&access=${encodeURIComponent(ACCESS)}` : ''}`;
        const r = await fetch(`${SERVER}/api/jobs/${encodeURIComponent(download.id)}/events?${query}`, { signal: controller.signal });
        check(r.status === 200, `HTTP ${r.status}`);
        check(/text\/event-stream/.test(r.headers.get('content-type') ?? ''), `content type ${r.headers.get('content-type')}`);
        const { value } = await r.body.getReader().read();
        const text = Buffer.from(value ?? []).toString('utf8');
        check(/snapshot/.test(text), `first event was not a snapshot: ${text.slice(0, 120)}`);
      } finally {
        clearTimeout(timer);
        controller.abort();
      }
    });
  }

  // 10. convert the downloaded file
  if (!SKIP.has('convert') && files?.files?.length) {
    await step('Convert the downloaded file (MP3 128k -> M4A)', async () => {
      const job = await runJob({ type: 'convert', url: download.sourceUrl || VIDEO, title: download.title, sourceJobId: download.id, files: [files.files[0].path], convert: { format: 'm4a', audioKbps: 128, videoQuality: 'balanced' } });
      check(job.state === 'completed', explainFailure(job));
      const out = await api(`/api/jobs/${encodeURIComponent(job.id)}/files`);
      check(out.files.length === 1 && /\.m4a$/i.test(out.files[0].name) && out.files[0].size > 1000, `unexpected output: ${JSON.stringify(out.files.map((f) => f.name))}`);
      return { note: `${out.files[0].name} (${out.files[0].size} bytes)` };
    });
  } else {
    skip('Convert the downloaded file', SKIP.has('convert') ? 'skipped by --skip' : 'no file to convert');
  }
} else if (info) {
  for (const n of ['Job lists its files', 'File downloads', 'Range requests', 'ZIP', 'Live events', 'Convert']) skip(n, 'the download did not complete');
}

// 11. transcript
if (videoId && !SKIP.has('transcript')) {
  await step('Transcript (TXT, English or any language)', async () => {
    const job = await runJob({ type: 'transcript', url: info.url || VIDEO, title: info.title, videoIds: [videoId], videoTitles: [info.title], transcript: { formats: ['txt'], languages: ['en'], anyLanguage: true, timestamps: false, combine: false, retries: 1 } });
    check(job.state === 'completed', explainFailure(job));
    const out = await api(`/api/jobs/${encodeURIComponent(job.id)}/files`);
    const txt = out.files.find((f) => /\.txt$/i.test(f.name));
    check(txt && txt.size > 20, `no transcript text file: ${JSON.stringify(out.files.map((f) => f.name))}`);
    const body = await (await fetch(SERVER + txt.url)).text();
    check(body.trim().split(/\s+/).length >= 5, 'the transcript has almost no words');
    return { note: `${txt.name}: ${body.trim().split(/\s+/).length} words; starts "${body.trim().slice(0, 60).replace(/\s+/g, ' ')}..."` };
  });
} else {
  skip('Transcript', videoId ? 'skipped by --skip' : 'no video id');
}

// 12. code extractor (soft: a talk with no code is not a bug)
if (videoId && !SKIP.has('code')) {
  await step('Code extractor runs', async () => {
    const job = await runJob({ type: 'code', url: info.url || VIDEO, title: info.title, videoIds: [videoId], videoTitles: [info.title], code: { language: 'auto', wrapInClass: false, searchComments: true, minCodeLines: 3, retries: 1 } });
    if (job.state === 'completed') {
      const out = await api(`/api/jobs/${encodeURIComponent(job.id)}/files`);
      return { note: `found ${out.files.length} file(s): ${out.files.map((f) => f.name).join(', ')}` };
    }
    const noCode = /no code|nothing to|no .*found/i.test(`${job.failureReason} ${(job.logs ?? []).join(' ')}`);
    if (noCode) return { warn: `finished with no code (normal for a video without code): ${job.failureReason}` };
    throw new Error(explainFailure(job));
  });
} else {
  skip('Code extractor', videoId ? 'skipped by --skip' : 'no video id');
}

// 13. privacy between browsers
if (download) {
  await step('Another browser cannot see this job', async () => {
    const other = randomUUID();
    const list = await api('/api/jobs', { session: other });
    check(!list.some((j) => j.id === download.id), "the job appears in another session's list");
    const status = await api(`/api/jobs/${encodeURIComponent(download.id)}`, { session: other }).then(() => 200, (e) => e.status);
    check(status === 404, `another session reading the job got ${status}, expected 404`);
    const del = await api(`/api/jobs/${encodeURIComponent(download.id)}`, { method: 'DELETE', session: other }).then(() => 204, (e) => e.status);
    check(del === 404, `another session deleting the job got ${del}, expected 404`);
  });
}

// 14. cleanup
await step('Delete the jobs this check made', async () => {
  let deleted = 0;
  for (const id of created) {
    await api(`/api/jobs/${encodeURIComponent(id)}`, { method: 'DELETE' });
    const gone = await api(`/api/jobs/${encodeURIComponent(id)}`).then(() => false, (e) => e.status === 404);
    check(gone, `job ${id} still exists after deleting it`);
    deleted++;
  }
  return { note: `${deleted} deleted` };
});

// ------------------------------------------------------------------------------------------------------
const count = (s) => results.filter((r) => r.status === s).length;
console.log(`\n${count('PASS')} passed, ${count('FAIL')} failed, ${count('WARN')} warnings, ${count('SKIP')} skipped`);
if (count('FAIL')) {
  console.log('\nPaste everything above this line back to get the failures fixed.');
  await exit(1);
}
await exit(0);
