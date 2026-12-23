// Tests scripts/live-check.mjs itself against a tiny fake Nextube server, including servers that misbehave,
// so the live check is known to catch the faults it claims to catch. Run with `pnpm check:livecheck`.
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { createServer } from 'node:http';
import { randomBytes } from 'node:crypto';

/** modes: closed (needs an access code), norange, leak, badzip, nocode */
function fakeServer(mode = {}) {
  const jobs = new Map(); // id -> { session, job, files: [{path,name,bytes}] }
  const blobs = new Map(); // token -> Buffer
  let next = 1;
  const json = (res, status, body) => {
    res.writeHead(status, { 'Content-Type': 'application/json' });
    res.end(body === undefined ? '' : JSON.stringify(body));
  };

  return createServer((req, res) => {
    const url = new URL(req.url, 'http://x');
    const path = url.pathname;
    const session = req.headers['x-nextube-session'] ?? '';
    const access = req.headers['x-nextube-access'] ?? url.searchParams.get('access') ?? '';
    let raw = '';
    req.on('data', (c) => (raw += c));
    req.on('end', () => {
      const body = raw ? JSON.parse(raw) : {};
      if (path === '/api/access') return json(res, 200, { required: !!mode.closed, granted: !mode.closed || access === 'sesame' });
      if (mode.closed && path.startsWith('/api/') && !path.startsWith('/api/files/') && access !== 'sesame') {
        return json(res, 401, { code: 'access_required', message: 'needs a code' });
      }
      if (path === '/api/system/status') return json(res, 200, { ytDlpReady: true, ytDlpVersion: '2026.1', ffmpegReady: true, ffmpegVersion: '8', denoReady: true, denoVersion: '2.9' });
      if (path === '/api/inspect') {
        const playlist = /list=/.test(body.url);
        const items = playlist ? [1, 2].map((n) => ({ id: `v${n}`, title: `Video ${n}` })) : [{ id: 'vid123', title: 'A talk' }];
        return json(res, 200, { kind: playlist ? 'playlist' : 'video', url: body.url, title: playlist ? 'A list' : 'A talk', channel: 'c', thumbnail: '', itemCount: items.length, truncated: false, items });
      }
      if (path === '/api/jobs' && req.method === 'POST') {
        const id = `job${next++}`;
        const type = body.type ?? 'download';
        const mk = (name, bytes) => ({ path: name, name, bytes });
        let files = [];
        let state = 'completed';
        let failureReason = null;
        if (type === 'download') files = [mk('talk.mp3', randomBytes(5000))];
        if (type === 'convert') files = [mk('talk.m4a', randomBytes(4000))];
        if (type === 'transcript') files = [mk('talk.en.txt', Buffer.from('hello world this is a short test transcript'))];
        if (type === 'code') {
          if (mode.nocode) { state = 'failed'; failureReason = 'No code found in this video'; } else files = [mk('Main.java', Buffer.from('class Main {}'))];
        }
        const job = { id, title: body.title ?? 't', sourceType: type, sourceUrl: body.url, formatLabel: type, progress: 100, speed: '', eta: '', state, logs: ['[x] done'], failureReason, failureFix: null, createdAt: new Date().toISOString(), finishedAt: new Date().toISOString(), thumbnail: '' };
        jobs.set(id, { session, job, files });
        return json(res, 200, job);
      }
      if (path === '/api/jobs' && req.method === 'GET') {
        return json(res, 200, [...jobs.values()].filter((j) => mode.leak || j.session === session).map((j) => j.job));
      }
      const m = /^\/api\/jobs\/([^/]+)(\/files|\/events)?$/.exec(path);
      if (m) {
        const entry = jobs.get(m[1]);
        if (!entry || (entry.session !== session && !mode.leak && !(m[2] === '/events' && url.searchParams.get('session') === entry.session))) return json(res, 404, { code: 'not_found', message: 'no such job' });
        if (req.method === 'DELETE') {
          jobs.delete(m[1]);
          res.writeHead(204);
          return res.end();
        }
        if (m[2] === '/events') {
          res.writeHead(200, { 'Content-Type': 'text/event-stream' });
          res.write(`event: snapshot\ndata: ${JSON.stringify({ type: 'snapshot', job: entry.job })}\n\n`);
          return; // stays open until the client leaves
        }
        if (m[2] === '/files') {
          const files = entry.files.map((f) => {
            const token = `${m[1]}-${f.name}-sig`;
            blobs.set(token, f.bytes);
            return { path: f.path, name: f.name, size: f.bytes.length, modifiedAt: new Date().toISOString(), url: `/api/files/${token}` };
          });
          const zipToken = `zip-${m[1]}`;
          blobs.set(zipToken, mode.badzip ? Buffer.from('not a zip at all, just text '.repeat(10)) : Buffer.concat([Buffer.from('PK\u0003\u0004'), Buffer.from(entry.files.map((f) => f.name).join('|')), randomBytes(200)]));
          return json(res, 200, { files, zipUrl: files.length ? `/api/files/${zipToken}` : null, totalSize: files.reduce((n, f) => n + f.size, 0) });
        }
        return json(res, 200, entry.job);
      }
      const f = /^\/api\/files\/(.+)$/.exec(path);
      if (f) {
        const bytes = blobs.get(f[1]);
        if (!bytes) return json(res, 403, { code: 'invalid_link', message: 'bad link' });
        const range = /^bytes=(\d*)-(\d*)$/.exec(req.headers.range ?? '');
        const head = { 'Content-Disposition': 'attachment; filename="x"', 'Accept-Ranges': 'bytes' };
        if (range && !mode.norange) {
          let [start, end] = [range[1], range[2]];
          if (start === '') { start = bytes.length - Number(end); end = bytes.length - 1; } else { start = Number(start); end = end === '' ? bytes.length - 1 : Number(end); }
          res.writeHead(206, { ...head, 'Content-Range': `bytes ${start}-${end}/${bytes.length}`, 'Content-Length': end - start + 1 });
          return res.end(bytes.subarray(start, end + 1));
        }
        res.writeHead(200, { ...head, 'Content-Length': bytes.length });
        return res.end(bytes);
      }
      json(res, 404, { code: 'not_found', message: 'nope' });
    });
  });
}

function runCheck(port, extra = [], withVideo = true) {
  return new Promise((resolve) => {
    const video = withVideo ? ['--video', 'https://www.youtube.com/watch?v=abc'] : [];
    const child = spawn(process.execPath, ['scripts/live-check.mjs', '--server', `http://127.0.0.1:${port}`, ...video, '--timeout', '20', ...extra], { stdio: ['ignore', 'pipe', 'pipe'] });
    let out = '';
    child.stdout.on('data', (d) => (out += d));
    child.stderr.on('data', (d) => (out += d));
    child.on('close', (code) => resolve({ code, out }));
  });
}

async function withServer(mode, fn) {
  const server = fakeServer(mode);
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  try {
    return await fn(server.address().port);
  } finally {
    server.closeAllConnections?.();
    await new Promise((r) => server.close(r));
  }
}

// a healthy open server: everything passes
await withServer({}, async (port) => {
  const r = await runCheck(port, ['--playlist', 'https://www.youtube.com/playlist?list=PLx']);
  assert.equal(r.code, 0, r.out);
  assert.match(r.out, /0 failed/);
  assert.match(r.out, /PASS {2}Download audio/);
  assert.match(r.out, /PASS {2}File supports range requests/);
  assert.match(r.out, /PASS {2}Convert the downloaded file/);
  assert.match(r.out, /PASS {2}Transcript/);
  assert.match(r.out, /PASS {2}Another browser cannot see this job/);
  assert.match(r.out, /PASS {2}Delete the jobs/);
});

// only a playlist given: its first video is used
await withServer({}, async (port) => {
  const r = await runCheck(port, ['--playlist', 'https://www.youtube.com/playlist?list=PLx'], false);
  assert.equal(r.code, 0, r.out);
  assert.match(r.out, /PASS {2}Pick the first video of the playlist/);
  assert.match(r.out, /PASS {2}Download audio/);
  assert.match(r.out, /PASS {2}Inspect a playlist link/);
});

// a placeholder link is refused with a clear message, before any request is made
for (const flag of ['--video', '--playlist']) {
  const r = await new Promise((resolve) => {
    const c = spawn(process.execPath, ['scripts/live-check.mjs', flag, 'https://www.youtube.com/watch?v=...'], { stdio: ['ignore', 'pipe', 'pipe'] });
    let out = '';
    c.stderr.on('data', (d) => (out += d));
    c.on('close', (code) => resolve({ code, out }));
  });
  assert.equal(r.code, 2);
  assert.match(r.out, /still a placeholder/);
}

// a closed site: works with the code, stops without it
await withServer({ closed: true }, async (port) => {
  const ok = await runCheck(port, ['--access', 'sesame']);
  assert.equal(ok.code, 0, ok.out);
  assert.match(ok.out, /closed site: refuses without the code/);
  const no = await runCheck(port);
  assert.equal(no.code, 1, no.out);
  assert.match(no.out, /pass --access CODE/);
});

// faults the check must notice
await withServer({ norange: true }, async (port) => {
  const r = await runCheck(port);
  assert.equal(r.code, 1);
  assert.match(r.out, /FAIL {2}File supports range requests/);
  assert.match(r.out, /expected HTTP 206, got 200/);
});
await withServer({ leak: true }, async (port) => {
  const r = await runCheck(port);
  assert.equal(r.code, 1);
  assert.match(r.out, /FAIL {2}Another browser cannot see this job/);
});
await withServer({ badzip: true }, async (port) => {
  const r = await runCheck(port);
  assert.equal(r.code, 1);
  assert.match(r.out, /FAIL {2}ZIP downloads and is a real ZIP/);
});

// a video without code is a warning, not a failure
await withServer({ nocode: true }, async (port) => {
  const r = await runCheck(port);
  assert.equal(r.code, 0, r.out);
  assert.match(r.out, /WARN {2}Code extractor runs/);
});

// nothing listening, and no video given
{
  const r = await runCheck(9); // port 9 (discard) is closed
  assert.equal(r.code, 1);
  assert.match(r.out, /FAIL {2}Server reachable/);
  const usage = await new Promise((resolve) => {
    const c = spawn(process.execPath, ['scripts/live-check.mjs'], { stdio: ['ignore', 'pipe', 'pipe'] });
    let out = '';
    c.stderr.on('data', (d) => (out += d));
    c.on('close', (code) => resolve({ code, out }));
  });
  assert.equal(usage.code, 2);
  assert.match(usage.out, /Give a short video/);
  assert.match(usage.out, /--playlist/);
}

console.log('LIVE CHECK SELF-TEST PASSED');
