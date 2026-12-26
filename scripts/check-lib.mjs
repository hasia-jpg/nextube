import assert from 'node:assert/strict';
import { mapJob, applyJobEvent, upsertJob, isTerminal, formatCreatedAt, MAX_LOG_LINES } from '../node_modules/.cache/nextube-checks/lib/jobs.js';
import { formatBytes, timeLeft, clock } from '../node_modules/.cache/nextube-checks/lib/format.js';
import { buildDownloadOptions, speedLimitFromLabel } from '../node_modules/.cache/nextube-checks/lib/downloadOptions.js';
import { buildTranscriptPayload, isLanguageCode } from '../node_modules/.cache/nextube-checks/lib/transcriptOptions.js';
import { buildCodePayload } from '../node_modules/.cache/nextube-checks/lib/codeOptions.js';
import { audioMegabytesPerMinute, buildConvertPayload, isAudioFormat, isMediaFile } from '../node_modules/.cache/nextube-checks/lib/convertOptions.js';
import { inspect, jobAction, getCookiesStatus, uploadCookies, deleteCookies, MAX_COOKIES_BYTES, watchJob, listJobFiles, deleteJob, serverUrl, ApiError, API_BASE, getAccessStatus, checkAccessCode } from '../node_modules/.cache/nextube-checks/lib/api.js';
import { getAccessCode, setAccessCode, clearAccessCode, ACCESS_HEADER, ACCESS_REQUIRED_EVENT } from '../node_modules/.cache/nextube-checks/lib/access.js';
import { getDefaultQuality, setDefaultQuality, getPreferredLanguages, setPreferredLanguages, isVideoQuality, DEFAULT_QUALITY, getDefaultAudio, setDefaultAudio, isAudioChoice, getDefaultSubtitleLanguages, setDefaultSubtitleLanguages, getDefaultTranscriptFormats, setDefaultTranscriptFormats } from '../node_modules/.cache/nextube-checks/lib/preferences.js';
import { isPreviewable, decodePreview, fetchPreview, findMatches, splitByMatches, MAX_MATCHES, PREVIEW_LIMIT_BYTES, PREVIEW_MAX_FILE_BYTES } from '../node_modules/.cache/nextube-checks/lib/preview.js';
import { routeFromHash, hashForRoute } from '../node_modules/.cache/nextube-checks/lib/routes.js';
import { parseLinks, MAX_BATCH_LINKS } from '../node_modules/.cache/nextube-checks/lib/links.js';
import { noticeFor, addNotice, MAX_NOTICES, browserNotifications, setBrowserNotifications, showBrowserNotification } from '../node_modules/.cache/nextube-checks/lib/notices.js';

const NOW = Date.parse('2026-12-04T12:00:00Z');
const dto = (o = {}) => ({ id: 'a1', title: 'T', sourceType: 'Playlist', sourceUrl: 'u', formatLabel: 'f', progress: 37.56789,
  speed: '--', eta: '--', state: 'running', logs: ['x'], failureReason: null, failureFix: null,
  createdAt: '2026-12-04T11:55:00Z', finishedAt: null, thumbnail: '', ...o });

// formatCreatedAt
assert.equal(formatCreatedAt('2026-12-04T11:59:40Z', NOW), 'Just now');
assert.equal(formatCreatedAt('2026-12-04T11:55:00Z', NOW), '5 min ago');
assert.equal(formatCreatedAt('2026-12-04T09:00:00Z', NOW), '3 h ago');
assert.equal(formatCreatedAt('2026-12-01T12:00:00Z', NOW), '3 d ago');
assert.equal(formatCreatedAt('2026-11-01T12:00:00Z', NOW), '2026-11-01');
assert.equal(formatCreatedAt('garbage', NOW), 'garbage');
assert.equal(formatCreatedAt('2026-12-04T12:00:05Z', NOW), 'Just now'); // clock skew never goes negative

// mapJob
const j = mapJob(dto(), NOW);
assert.equal(j.progress, 37.6); assert.equal(j.createdAt, '5 min ago'); assert.equal(j.failureReason, undefined);
assert.equal(mapJob(dto({ progress: 250 }), NOW).progress, 100);
assert.equal(mapJob(dto({ sourceType: 'Weird' }), NOW).sourceType, 'Video');
assert.equal(mapJob(dto({ state: 'nonsense' }), NOW).state, 'failed');
assert.equal(mapJob(dto({ state: 'cancelled', failureReason: 'r', failureFix: 'f' }), NOW).failureFix, 'f');

// events
let jobs = applyJobEvent([], { type: 'snapshot', job: dto() }, NOW);
assert.equal(jobs.length, 1);
jobs = applyJobEvent(jobs, { type: 'progress', jobId: 'a1', progress: 50, speed: '1.0 MiB/s', eta: '00:05' }, NOW);
assert.deepEqual([jobs[0].progress, jobs[0].speed, jobs[0].eta], [50, '1.0 MiB/s', '00:05']);
jobs = applyJobEvent(jobs, { type: 'log', jobId: 'a1', line: 'hello' }, NOW);
assert.equal(jobs[0].logs.at(-1), 'hello');
jobs = applyJobEvent(jobs, { type: 'state', jobId: 'a1', state: 'paused', progress: 50 }, NOW);
assert.equal(jobs[0].state, 'paused');
jobs = applyJobEvent(jobs, { type: 'state', jobId: 'a1', state: 'not-a-state', progress: 50 }, NOW);
assert.equal(jobs[0].state, 'paused');                       // unknown state ignored
const before = jobs;
assert.equal(applyJobEvent(jobs, { type: 'log', jobId: 'zzz', line: 'x' }, NOW)[0], before[0]); // other job untouched
assert.equal(applyJobEvent(jobs, { type: 'log', jobId: 'zzz', line: 'x' }, NOW).length, 1);      // unknown id ignored
// log cap
let big = jobs;
for (let i = 0; i < MAX_LOG_LINES + 20; i++) big = applyJobEvent(big, { type: 'log', jobId: 'a1', line: 'l' + i }, NOW);
assert.equal(big[0].logs.length, MAX_LOG_LINES); assert.equal(big[0].logs.at(-1), 'l' + (MAX_LOG_LINES + 19));
// snapshot replaces an existing job and keeps order
let two = upsertJob(applyJobEvent([], { type: 'snapshot', job: dto({ id: 'old' }) }, NOW), mapJob(dto({ id: 'new' }), NOW));
assert.deepEqual(two.map((x) => x.id), ['new', 'old']);
two = applyJobEvent(two, { type: 'snapshot', job: dto({ id: 'old', state: 'completed' }) }, NOW);
assert.deepEqual(two.map((x) => [x.id, x.state]), [['new', 'running'], ['old', 'completed']]);
assert.ok(isTerminal('completed') && isTerminal('failed') && isTerminal('cancelled'));
assert.ok(!isTerminal('queued') && !isTerminal('running') && !isTerminal('paused'));

// options
const base = { kind: 'playlist', quality: '720p', audioOnly: 'Off', subLangs: ['en', 'es'], subMode: 'manual', embedCover: false,
  embedChapters: true, embedTags: false, includeShorts: false, includeLive: false, skipDownloaded: true,
  speedLimit: 'Unlimited', retryPasses: '3', rangeStart: '1', rangeEnd: '', sinceDate: '', selectedIds: ['a', 'b'] };
let o = buildDownloadOptions(base);
assert.deepEqual(o, { quality: '720p', audioOnly: false, audioFormat: 'mp3', subtitleLangs: ['en', 'es'], includeAutoSubs: false,
  embedChapters: true, embedTags: false, embedCover: false, retryPasses: 3, skipDownloaded: true, includeShorts: false, includeLive: false, selectedIds: ['a', 'b'] });
assert.equal(buildDownloadOptions({ ...base, quality: 'Best' }).quality, 'best');
o = buildDownloadOptions({ ...base, audioOnly: 'M4A' });
assert.deepEqual([o.audioOnly, o.audioFormat, o.subtitleLangs], [true, 'm4a', []]);
assert.equal(buildDownloadOptions({ ...base, subMode: 'auto' }).includeAutoSubs, true);
{ const o = buildDownloadOptions({ ...base, embedCover: true }); assert.equal(o.embedCover, true); assert.equal(o.embedTags, false); } // separate switches
assert.equal(buildDownloadOptions({ ...base, speedLimit: '10 MB/s' }).speedLimit, '10M');
assert.equal('speedLimit' in buildDownloadOptions(base), false);
assert.equal(speedLimitFromLabel('2 MB/s'), '2M'); assert.equal(speedLimitFromLabel('500 KB/s'), '500K'); assert.equal(speedLimitFromLabel('Unlimited'), undefined);
assert.equal(buildDownloadOptions({ ...base, retryPasses: 'x' }).retryPasses, 3);
assert.equal(buildDownloadOptions({ ...base, sinceDate: '2025-01-31' }).sinceDate, '2025-01-31');
assert.equal('sinceDate' in buildDownloadOptions({ ...base, sinceDate: '31/01/2025' }), false);
// ranges
assert.equal('rangeStart' in buildDownloadOptions(base), false);                               // 1..all = no range
o = buildDownloadOptions({ ...base, rangeStart: '3', rangeEnd: '10' }); assert.deepEqual([o.rangeStart, o.rangeEnd], [3, 10]);
o = buildDownloadOptions({ ...base, rangeStart: '1', rangeEnd: '8' }); assert.deepEqual([o.rangeStart, o.rangeEnd], [1, 8]);
o = buildDownloadOptions({ ...base, rangeStart: '5', rangeEnd: '' }); assert.deepEqual([o.rangeStart, o.rangeEnd], [5, undefined]);
o = buildDownloadOptions({ ...base, rangeStart: '5', rangeEnd: '2' }); assert.deepEqual([o.rangeStart, o.rangeEnd], [5, 5]);       // end never before start
o = buildDownloadOptions({ ...base, rangeStart: '0', rangeEnd: '-3' }); assert.equal('rangeStart' in o, false);
// a single video has no range and no id list
o = buildDownloadOptions({ ...base, kind: 'video', rangeStart: '3', rangeEnd: '10' });
assert.equal('rangeStart' in o, false); assert.equal('selectedIds' in o, false);

// api: errors
const respond = (status, body, json = true) => async () => ({ ok: status < 400, status, text: async () => (json ? JSON.stringify(body) : '<html>'), json: async () => body });
globalThis.fetch = respond(400, { code: 'invalid_options', message: 'quality must be one of [best]' });
await assert.rejects(inspect('x'), (e) => e instanceof ApiError && e.code === 'invalid_options' && e.message.startsWith('quality') && e.status === 400);
globalThis.fetch = respond(500, null, false);
await assert.rejects(inspect('x'), (e) => e.code === 'unavailable' && /port 8080/.test(e.message));
globalThis.fetch = respond(404, null, false);
await assert.rejects(jobAction('a', 'pause'), (e) => e.code === 'error' && e.status === 404);
globalThis.fetch = async () => { throw new TypeError('fetch failed'); };
await assert.rejects(inspect('x'), (e) => e.code === 'network');
// request shapes
let seen;
globalThis.fetch = async (path, init) => { seen = { path, init }; return { ok: true, status: 200, json: async () => ({}) }; };
await inspect('https://youtu.be/x', { includeShorts: true });
assert.equal(seen.path, '/api/inspect'); assert.equal(seen.init.method, 'POST');
assert.deepEqual(JSON.parse(seen.init.body), { url: 'https://youtu.be/x', includeShorts: true, includeLive: false });
await jobAction('a/b', 'retry');
assert.equal(seen.path, '/api/jobs/a%2Fb/retry'); assert.equal(seen.init.method, 'POST');
// no VITE_API_URL here, so requests stay on the same site
assert.equal(API_BASE, '');
// ---- session id ----
const VALID = /^[A-Za-z0-9_-]{16,64}$/;
const SESSION_URL = '../node_modules/.cache/nextube-checks/lib/session.js';
const fresh = (n) => import(`${SESSION_URL}?fresh=${n}`);   // a new module instance each time
const store = new Map();
globalThis.localStorage = { getItem: (k) => (store.has(k) ? store.get(k) : null), setItem: (k, v) => void store.set(k, v) };

let sessionModule = await fresh(1);
const first = sessionModule.getSessionId();
assert.match(first, VALID);
assert.equal(sessionModule.getSessionId(), first);                    // stable within a page
assert.equal(store.get('nextube.session'), first);                    // saved for the next visit
assert.equal((await fresh(2)).getSessionId(), first);                 // a reload finds the saved id
store.set('nextube.session', 'not valid!');
const replaced = (await fresh(3)).getSessionId();                      // a damaged saved value is replaced
assert.match(replaced, VALID); assert.notEqual(replaced, 'not valid!');
assert.equal(store.get('nextube.session'), replaced);
globalThis.localStorage = { getItem: () => { throw new Error('blocked'); }, setItem: () => { throw new Error('blocked'); } };
const inMemory = (await fresh(4)).getSessionId();                      // blocked storage still works
assert.match(inMemory, VALID);
assert.equal((await fresh(5)).getSessionId() === inMemory, false);    // but is not remembered across loads
globalThis.localStorage = { getItem: (k) => (store.has(k) ? store.get(k) : null), setItem: (k, v) => void store.set(k, v) };
assert.equal((await fresh(6)).getSessionId(), replaced);                // storage is back: the saved id is found again

// every request carries the id, the stream URL carries it as a query parameter
const sent = [];
globalThis.fetch = async (path, init) => { sent.push(init.headers); return { ok: true, status: 200, json: async () => ({}) }; };
await inspect('https://youtu.be/x');
await jobAction('abc', 'cancel');
for (const headers of sent) {
  assert.match(headers['X-Nextube-Session'], VALID);
  assert.equal(headers['Content-Type'], 'application/json');
}
assert.equal(sent[0]['X-Nextube-Session'], sent[1]['X-Nextube-Session']);
// ---- files and delete ----
assert.equal(formatBytes(0), '0 B'); assert.equal(formatBytes(512), '512 B'); assert.equal(formatBytes(1536), '1.5 KB');
assert.equal(formatBytes(10240), '10 KB'); assert.equal(formatBytes(1048576), '1.0 MB'); assert.equal(formatBytes(5368709120), '5.0 GB');
assert.equal(formatBytes(1024 ** 4 * 3), '3.0 TB'); assert.equal(formatBytes(1024 ** 5), '1024 TB');   // no unit beyond TB
assert.equal(formatBytes(-1), '—'); assert.equal(formatBytes(NaN), '—'); assert.equal(formatBytes(Infinity), '—');
let call;
globalThis.fetch = async (path, init) => { call = { path, init }; return { ok: true, status: 200, json: async () => ({ files: [], zipUrl: null, totalSize: 0 }) }; };
const listing = await listJobFiles('a/b');
assert.equal(call.path, '/api/jobs/a%2Fb/files'); assert.deepEqual(listing, { files: [], zipUrl: null, totalSize: 0 });
assert.match(call.init.headers['X-Nextube-Session'], VALID);
globalThis.fetch = async (path, init) => { call = { path, init }; return { ok: true, status: 204, json: async () => { throw new Error('no body'); } }; };
assert.equal(await deleteJob('abc'), undefined);                       // a 204 has no body and must not throw
assert.equal(call.path, '/api/jobs/abc'); assert.equal(call.init.method, 'DELETE');
globalThis.fetch = async () => ({ ok: false, status: 409, text: async () => JSON.stringify({ code: 'invalid_state', message: 'Cannot delete a running job. Cancel it first.' }) });
await assert.rejects(deleteJob('abc'), (e) => e.code === 'invalid_state' && e.status === 409 && /Cancel it first/.test(e.message));
assert.equal(serverUrl('/api/files/tok.sig'), '/api/files/tok.sig');   // no VITE_API_URL here: same site

let streamUrl;
globalThis.EventSource = class { constructor(u) { streamUrl = u; } addEventListener() {} close() {} };
watchJob('a/b', () => {});
assert.match(streamUrl, /^\/api\/jobs\/a%2Fb\/events\?session=[A-Za-z0-9_-]{16,64}$/);
// timeLeft
assert.equal(timeLeft('2026-12-05T11:00:00Z', NOW), '23 h');
assert.equal(timeLeft('2026-12-04T12:45:30Z', NOW), '45 min');
assert.equal(timeLeft('2026-12-04T12:00:20Z', NOW), 'under a minute');
assert.equal(timeLeft('2026-12-04T11:59:00Z', NOW), 'expired');
assert.equal(timeLeft('nope', NOW), '');

// cookies calls: plain text body, session header, 204 on delete
{
  const calls = [];
  const realFetch = globalThis.fetch;
  globalThis.fetch = async (url, init) => {
    calls.push({ url, init });
    if (init.method === 'DELETE') return new Response(null, { status: 204 });
    if (init.method === 'PUT') return new Response(JSON.stringify({ present: true, count: 2, savedAt: 'a', expiresAt: 'b', ignored: 1 }), { status: 200 });
    return new Response(JSON.stringify({ present: false, count: null, savedAt: null, expiresAt: null, ignored: null }), { status: 200 });
  };
  try {
    assert.equal((await getCookiesStatus()).present, false);
    const up = await uploadCookies('# Netscape HTTP Cookie File\n');
    assert.equal(up.count, 2); assert.equal(up.ignored, 1);
    assert.equal(calls[1].init.method, 'PUT');
    assert.equal(calls[1].init.body, '# Netscape HTTP Cookie File\n');
    assert.match(calls[1].init.headers['Content-Type'], /^text\/plain/);
    assert.ok(calls[1].init.headers['X-Nextube-Session'], 'session header is sent');
    assert.equal(await deleteCookies(), undefined);
    assert.equal(calls[2].init.method, 'DELETE');
    assert.equal(MAX_COOKIES_BYTES, 524288);
  } finally {
    globalThis.fetch = realFetch;
  }
}

// transcript payload
{
  const payload = buildTranscriptPayload({
    source: { url: 'https://www.youtube.com/playlist?list=PL1', title: 'Course', thumbnail: '' },
    videos: [{ id: 'AAAAAAAAAAA', title: 'One' }, { id: 'BBBBBBBBBBB', title: 'Two' }],
    formats: ['MD', 'SRT'],
    languages: ['en', 'pt-BR', 'en; rm -rf', '--exec'],
    anyLanguage: false,
    timestamps: true,
    combine: false,
    delayMs: '500',
    retries: 'lots',
  });
  assert.equal(payload.type, 'transcript');
  assert.deepEqual(payload.videoIds, ['AAAAAAAAAAA', 'BBBBBBBBBBB']);
  assert.deepEqual(payload.videoTitles, ['One', 'Two']);
  assert.deepEqual(payload.transcript.formats, ['md', 'srt']);
  assert.deepEqual(payload.transcript.languages, ['en', 'pt-BR'], 'bad codes never leave the browser');
  assert.equal(payload.transcript.delayMillis, 500);
  assert.equal('retries' in payload.transcript, false, 'a non-number is left to the default');
  assert.equal(payload.thumbnail, undefined);
  assert.equal(payload.transcript.combine, false);
  assert.ok(isLanguageCode('zh-Hans-CN') && !isLanguageCode('e') && !isLanguageCode('en-') && !isLanguageCode('en-US-x-y-z'));
}

// code payload
{
  const form = {
    source: { url: 'https://www.youtube.com/playlist?list=PL1', title: 'Course', thumbnail: 'https://i.ytimg.com/x.jpg' },
    videos: [{ id: 'AAAAAAAAAAA', title: 'One' }],
    language: 'c++', wrapInClass: false, searchComments: true, minLines: '3', delayMs: '', retries: 'x',
  };
  const payload = buildCodePayload(form);
  assert.equal(payload.type, 'code');
  assert.deepEqual(payload.videoIds, ['AAAAAAAAAAA']);
  assert.equal(payload.code.language, 'c++');
  assert.equal(payload.code.wrapInClass, false);
  assert.equal(payload.code.minCodeLines, 3);
  assert.equal('delayMillis' in payload.code, false);
  assert.equal('retries' in payload.code, false);
  assert.equal(payload.thumbnail, 'https://i.ytimg.com/x.jpg');
  assert.equal(buildCodePayload({ ...form, language: 'cobol' }).code.language, 'auto', 'unknown languages fall back to auto');
}

// convert payload
{
  const form = {
    sourceJob: { id: 'job-1', url: 'https://www.youtube.com/watch?v=AAAAAAAAAAA', title: 'Lecture' },
    files: ['Lecture/01 - Intro.mp4', 'a.mkv'],
    format: 'webm', audioKbps: 128, videoQuality: 'compact',
  };
  const payload = buildConvertPayload(form);
  assert.equal(payload.type, 'convert');
  assert.equal(payload.sourceJobId, 'job-1');
  assert.deepEqual(payload.files, ['Lecture/01 - Intro.mp4', 'a.mkv']);
  assert.deepEqual(payload.convert, { format: 'webm', audioKbps: 128, videoQuality: 'compact' });
  assert.equal(buildConvertPayload({ ...form, format: 'avi', videoQuality: 'ultra' }).convert.format, 'mp3');
  assert.equal(buildConvertPayload({ ...form, videoQuality: 'ultra' }).convert.videoQuality, 'balanced');
  assert.ok(isMediaFile('x.MP4') && isMediaFile('a/b.flac') && !isMediaFile('notes.md') && !isMediaFile('.mp4') && !isMediaFile('index.csv'));
  assert.ok(isAudioFormat('mp3') && isAudioFormat('m4a') && !isAudioFormat('mp4') && !isAudioFormat('x'));
  assert.equal(audioMegabytesPerMinute(192), 1.4);
  assert.equal(audioMegabytesPerMinute(320), 2.3);
}

// ---- access code ----
{
  const accessStore = new Map();
  globalThis.localStorage = {
    getItem: (k) => (accessStore.has(k) ? accessStore.get(k) : null),
    setItem: (k, v) => void accessStore.set(k, v),
    removeItem: (k) => void accessStore.delete(k),
  };
  assert.equal(getAccessCode(), null);

  // no code held: no header is sent
  let sentHeaders;
  const answer = (body) => async (path, init) => { sentHeaders = init.headers; return { ok: true, status: 200, json: async () => body }; };
  globalThis.fetch = answer({ required: false, granted: true });
  assert.deepEqual(await getAccessStatus(), { required: false, granted: true });
  assert.equal(ACCESS_HEADER in sentHeaders, false);

  // a code is trimmed, saved, and sent with every request
  setAccessCode('  s3cret ');
  assert.equal(getAccessCode(), 's3cret');
  assert.equal(accessStore.get('nextube.access'), 's3cret');
  await getAccessStatus();
  assert.equal(sentHeaders[ACCESS_HEADER], 's3cret');

  // checking a typed code sends that one, and does not save it
  await checkAccessCode(' other ');
  assert.equal(sentHeaders[ACCESS_HEADER], 'other');
  assert.equal(getAccessCode(), 's3cret');

  // the live stream carries the code in its address
  watchJob('a/b', () => {});
  assert.match(streamUrl, /^\/api\/jobs\/a%2Fb\/events\?session=[A-Za-z0-9_-]{16,64}&access=s3cret$/);
  setAccessCode('a b&c');
  watchJob('x', () => {});
  assert.match(streamUrl, /&access=a%20b%26c$/);               // special characters are escaped
  setAccessCode('s3cret');

  // the server refusing the code clears it and tells the page to show the gate
  const fired = [];
  globalThis.dispatchEvent = (e) => void fired.push(e.type);
  globalThis.fetch = respond(401, { code: 'access_required', message: 'This site needs an access code.' });
  await assert.rejects(inspect('x'), (e) => e instanceof ApiError && e.code === 'access_required' && e.status === 401);
  assert.equal(getAccessCode(), null);
  assert.equal(accessStore.has('nextube.access'), false);
  assert.deepEqual(fired, [ACCESS_REQUIRED_EVENT]);

  // a lockout is an ordinary error and does not clear a good code
  setAccessCode('s3cret');
  globalThis.fetch = respond(429, { code: 'rate_limited', message: 'Too many wrong access codes.' });
  await assert.rejects(getAccessStatus(), (e) => e.code === 'rate_limited' && e.status === 429);
  assert.equal(getAccessCode(), 's3cret');
  assert.equal(fired.length, 1);

  // blocked storage still works for the length of the page
  globalThis.localStorage = { getItem: () => { throw new Error('blocked'); }, setItem: () => { throw new Error('blocked'); }, removeItem: () => { throw new Error('blocked'); } };
  setAccessCode('mem');
  assert.equal(getAccessCode(), 'mem');
  clearAccessCode();
  assert.equal(getAccessCode(), null);
  delete globalThis.dispatchEvent;
}

// ---- saved preferences ----
{
  const prefStore = new Map();
  globalThis.localStorage = { getItem: (k) => (prefStore.has(k) ? prefStore.get(k) : null), setItem: (k, v) => void prefStore.set(k, v), removeItem: (k) => void prefStore.delete(k) };
  assert.equal(getDefaultQuality(), DEFAULT_QUALITY);                      // nothing saved: 1080p
  assert.deepEqual(getPreferredLanguages(), ['en', 'en-US']);
  setDefaultQuality('720p');
  assert.equal(getDefaultQuality(), '720p');
  prefStore.set('nextube.pref.quality', 'ultra');                          // a damaged value is ignored
  assert.equal(getDefaultQuality(), '1080p');
  assert.ok(isVideoQuality('Best') && isVideoQuality('360p') && !isVideoQuality('4K') && !isVideoQuality(7));
  setPreferredLanguages(['es', 'pt-BR']);
  assert.deepEqual(getPreferredLanguages(), ['es', 'pt-BR']);
  prefStore.set('nextube.pref.languages', JSON.stringify(['es', 'es', 'not a language!', 5, '--exec', 'de']));
  assert.deepEqual(getPreferredLanguages(), ['es', 'de']);                 // junk dropped, duplicates merged
  prefStore.set('nextube.pref.languages', JSON.stringify([]));
  assert.deepEqual(getPreferredLanguages(), ['en', 'en-US']);              // empty falls back to the defaults
  prefStore.set('nextube.pref.languages', '{not json');
  assert.deepEqual(getPreferredLanguages(), ['en', 'en-US']);
  prefStore.set('nextube.pref.languages', '"en"');
  assert.deepEqual(getPreferredLanguages(), ['en', 'en-US']);              // wrong shape
  globalThis.localStorage = { getItem: () => { throw new Error('blocked'); }, setItem: () => { throw new Error('blocked'); } };
  assert.equal(getDefaultQuality(), '1080p');                              // blocked storage still works
  setDefaultQuality('Best'); setPreferredLanguages(['fr']);
  assert.deepEqual(getPreferredLanguages(), ['en', 'en-US']);
}

// ---- file preview ----
{
  assert.ok(isPreviewable('talk.en.txt', 1200) && isPreviewable('Main.JAVA', 10) && isPreviewable('index.csv', 500) && isPreviewable('a.srt', 1));
  assert.ok(!isPreviewable('song.mp3', 1000) && !isPreviewable('noextension', 10) && !isPreviewable('x.txt.exe', 10) && !isPreviewable('archive.zip', 10));
  assert.ok(!isPreviewable('empty.txt', 0), 'an empty file has nothing to show');
  assert.ok(isPreviewable('big.txt', PREVIEW_MAX_FILE_BYTES) && !isPreviewable('big.txt', PREVIEW_MAX_FILE_BYTES + 1));

  assert.deepEqual(decodePreview(new TextEncoder().encode('héllo ✓'), false), { text: 'héllo ✓', truncated: false });
  assert.equal(decodePreview(new Uint8Array([0xef, 0xbb, 0xbf, 0x68, 0x69]), false).text, 'hi', 'a byte-order mark is dropped');
  const cutInsideACharacter = new TextEncoder().encode('ab✓').subarray(0, 4);       // 2 bytes of the 3-byte check mark
  assert.deepEqual(decodePreview(cutInsideACharacter, true), { text: 'ab', truncated: true });
  assert.equal(decodePreview(cutInsideACharacter, false).text.endsWith('\uFFFD'), true, 'only a truncated file loses the broken character');

  // the request asks for the first part only, and understands a range reply
  let sent;
  const reply = (status, body) => async (url, init) => { sent = { url, init }; return { status, ok: status < 400, arrayBuffer: async () => body }; };
  globalThis.fetch = reply(206, new TextEncoder().encode('hello transcript').buffer);
  const small = await fetchPreview('/api/files/tok', 16);
  assert.equal(sent.url, '/api/files/tok');
  assert.equal(sent.init.headers.Range, `bytes=0-${PREVIEW_LIMIT_BYTES - 1}`);
  assert.deepEqual(small, { text: 'hello transcript', truncated: false });
  assert.equal((await fetchPreview('/api/files/tok', 900000)).truncated, true, 'the file is longer than what came back');

  // a server that ignores the range and sends everything is cut at the limit
  globalThis.fetch = reply(200, new TextEncoder().encode('x'.repeat(PREVIEW_LIMIT_BYTES + 500)).buffer);
  const long = await fetchPreview('/api/files/tok', PREVIEW_LIMIT_BYTES + 500);
  assert.equal(long.text.length, PREVIEW_LIMIT_BYTES);
  assert.equal(long.truncated, true);

  // errors become readable messages
  globalThis.fetch = reply(403, new ArrayBuffer(0));
  await assert.rejects(fetchPreview('/api/files/tok', 10), /no longer available/);
  globalThis.fetch = reply(500, new ArrayBuffer(0));
  await assert.rejects(fetchPreview('/api/files/tok', 10), /could not send this file \(500\)/);
  globalThis.fetch = async () => { throw new TypeError('network down'); };
  await assert.rejects(fetchPreview('/api/files/tok', 10), /Could not reach the server/);
}

// ---- search inside a preview ----
{
  assert.deepEqual(findMatches('The cat sat. The CAT ran. concatenate', 'cat'), [4, 17, 29], 'case-insensitive, also inside words');
  assert.deepEqual(findMatches('aaaa', 'aa'), [0, 2], 'matches do not overlap');
  assert.deepEqual(findMatches('abc', ''), []);
  assert.deepEqual(findMatches('abc', '   '), []);
  assert.deepEqual(findMatches('abc', 'xyz'), []);
  assert.deepEqual(findMatches('  hello world ', '  hello '), [2], 'the query is trimmed');
  assert.deepEqual(findMatches('a.b a.b', '.'), [1, 5], 'characters that mean something in a pattern are plain text');
  assert.deepEqual(findMatches('x(y)z', '(y)'), [1]);
  assert.equal(findMatches('a '.repeat(5000), 'a').length, MAX_MATCHES, 'the number of matches is capped');
  assert.deepEqual(findMatches('İstanbul istanbul', 'istanbul'), [9], 'text with a length-changing character is searched by exact case, with positions kept right');

  const text = 'The cat sat. The CAT ran.';
  const starts = findMatches(text, 'cat');
  const segs = splitByMatches(text, starts, 3);
  assert.equal(segs.map((x) => x.text).join(''), text, 'the pieces put back together are the original text');
  assert.deepEqual(segs.filter((x) => x.match >= 0).map((x) => [x.text, x.match]), [['cat', 0], ['CAT', 1]]);
  assert.deepEqual(splitByMatches('abc', [], 3), [{ text: 'abc', match: -1 }]);
  assert.deepEqual(splitByMatches('abc', [0], 3), [{ text: 'abc', match: 0 }], 'a match that is the whole text');
  assert.deepEqual(splitByMatches('', [], 3), []);
}

// ---- the other saved defaults (audio, subtitle languages, transcript formats) ----
{
  const store = new Map();
  globalThis.localStorage = { getItem: (k) => (store.has(k) ? store.get(k) : null), setItem: (k, v) => void store.set(k, v), removeItem: (k) => void store.delete(k) };
  assert.equal(getDefaultAudio(), 'Off');
  assert.deepEqual(getDefaultSubtitleLanguages(), ['en']);
  assert.deepEqual(getDefaultTranscriptFormats(), ['MD']);

  setDefaultAudio('M4A');
  assert.equal(getDefaultAudio(), 'M4A');
  store.set('nextube.pref.audio', 'FLAC');
  assert.equal(getDefaultAudio(), 'Off', 'an unknown value is ignored');
  assert.ok(isAudioChoice('MP3') && isAudioChoice('Off') && !isAudioChoice('mp3') && !isAudioChoice(null));

  setDefaultSubtitleLanguages(['ja', 'en', 'es']);
  assert.deepEqual(getDefaultSubtitleLanguages(), ['en', 'es', 'ja'], 'kept in the order the screen shows them');
  setDefaultSubtitleLanguages(['fr', 'en', 'en', 'xx']);
  assert.deepEqual(getDefaultSubtitleLanguages(), ['en'], 'values the Download screen cannot show are dropped, repeats merged');
  setDefaultSubtitleLanguages(['fr']);
  assert.deepEqual(getDefaultSubtitleLanguages(), ['en'], 'nothing usable left: the default');

  setDefaultTranscriptFormats(['VTT', 'TXT']);
  assert.deepEqual(getDefaultTranscriptFormats(), ['TXT', 'VTT']);
  setDefaultTranscriptFormats(['txt', 'DOCX']);
  assert.deepEqual(getDefaultTranscriptFormats(), ['MD'], 'format codes are exact and must be known');
  store.set('nextube.pref.formats', '[1,2');
  assert.deepEqual(getDefaultTranscriptFormats(), ['MD'], 'damaged JSON');
  store.set('nextube.pref.formats', '{"a":1}');
  assert.deepEqual(getDefaultTranscriptFormats(), ['MD'], 'wrong shape');
  store.set('nextube.pref.subtitles', JSON.stringify([]));
  assert.deepEqual(getDefaultSubtitleLanguages(), ['en'], 'empty list');

  globalThis.localStorage = { getItem: () => { throw new Error('blocked'); }, setItem: () => { throw new Error('blocked'); } };
  assert.equal(getDefaultAudio(), 'Off');
  assert.deepEqual(getDefaultTranscriptFormats(), ['MD']);
  setDefaultAudio('MP3'); setDefaultSubtitleLanguages(['de']); setDefaultTranscriptFormats(['JSON']);   // must not throw
}

// ---- repository download option ----
{
  const form = { source: { url: 'u', title: 't', thumbnail: '' }, videos: [{ id: 'a', title: 'A' }], language: 'auto', wrapInClass: true, searchComments: true, minLines: '', delayMs: '', retries: '' };
  assert.equal('downloadRepos' in buildCodePayload(form).code, false, 'off by default: nothing extra is sent');
  assert.equal('downloadRepos' in buildCodePayload({ ...form, downloadRepos: false }).code, false);
  assert.equal(buildCodePayload({ ...form, downloadRepos: true }).code.downloadRepos, true);
  assert.equal('readScreen' in buildCodePayload({ ...form, readScreen: false }).code, false);
  assert.equal(buildCodePayload({ ...form, readScreen: true }).code.readScreen, true);
}

// ---- screens in the address ----
for (const route of ['dashboard', 'download', 'transcripts', 'code-extractor', 'convert', 'queue', 'settings', 'landing']) {
  assert.equal(routeFromHash(hashForRoute(route), false), route);
}
for (const hash of ['', '#', '#/', '#features', '#/nope', '#queue', '#/landing']) assert.equal(routeFromHash(hash, false), 'landing', hash);
assert.equal(routeFromHash('#/design-system', false), 'landing', 'not in a production build');
assert.equal(routeFromHash('#/design-system', true), 'design-system');

// ---- several links at once ----
{
  const a = 'https://www.youtube.com/watch?v=AAAAAAAAAAA';
  const r = parseLinks(`${a}\r\n\n  youtu.be/BBBBBBBBBBB, https://m.youtube.com/@someone\n${a}\nMy lecture notes\nhttps://vimeo.com/1\nLesson 1: <${a}&t=5>.`);
  assert.deepEqual(r.links, [a, 'https://youtu.be/BBBBBBBBBBB', 'https://m.youtube.com/@someone', `${a}&t=5`]);
  assert.deepEqual(r.rejected, ['My lecture notes', 'https://vimeo.com/1']);
  assert.equal(r.extra, 0);
  assert.deepEqual(parseLinks('https://youtube.com.evil.example/watch?v=1 javascript:alert(1) https://youtube.com').links, []);
  const many = parseLinks(Array.from({ length: MAX_BATCH_LINKS + 3 }, (_, i) => `https://youtu.be/${i}`).join('\n'));
  assert.equal(many.links.length, MAX_BATCH_LINKS); assert.equal(many.extra, 3);
  assert.deepEqual(parseLinks('  \n '), { links: [], rejected: [], extra: 0 });
}

// ---- notifications ----
{
  assert.equal(noticeFor(mapJob(dto({ state: 'running' }))), null);
  assert.equal(noticeFor(mapJob(dto({ state: 'cancelled' }))), null, 'the person did that themselves');
  const done = noticeFor(mapJob(dto({ state: 'completed' })), NOW);
  assert.equal(done.failed, false); assert.equal(done.read, false);
  const failed = noticeFor(mapJob(dto({ state: 'failed', failureReason: 'This video is private.' })), NOW);
  assert.equal(failed.failed, true); assert.equal(failed.detail, 'This video is private.');
  let list = [];
  for (let i = 0; i < MAX_NOTICES + 5; i++) list = addNotice(list, { ...done, id: String(i) });
  assert.equal(list.length, MAX_NOTICES); assert.equal(list[0].id, String(MAX_NOTICES + 4), 'newest first');

  const store = new Map();
  globalThis.localStorage = { getItem: (k) => store.get(k) ?? null, setItem: (k, v) => void store.set(k, v) };
  assert.equal(browserNotifications(), 'unsupported');
  assert.equal(await setBrowserNotifications(true), 'unsupported');
  const shown = [];
  class Fake { static permission = 'default'; static answer = 'granted';
    static async requestPermission() { Fake.permission = Fake.answer; return Fake.answer; }
    constructor(title, options) { shown.push([title, options.body]); } }
  globalThis.Notification = Fake;
  assert.equal(browserNotifications(), 'off');
  showBrowserNotification(done, () => {}); assert.equal(shown.length, 0, 'silent until switched on');
  assert.equal(await setBrowserNotifications(true), 'on');
  showBrowserNotification(done, () => {}); assert.deepEqual(shown, [['Job finished', 'T\nFinished. The files are ready.']]);
  assert.equal(await setBrowserNotifications(false), 'off');
  Fake.permission = 'default'; Fake.answer = 'denied';
  assert.equal(await setBrowserNotifications(true), 'blocked');
  Fake.permission = 'granted'; store.set('nextube.pref.notify', '1');
  globalThis.Notification = class { static permission = 'granted'; constructor() { throw new TypeError('Illegal constructor'); } };
  showBrowserNotification(done, () => {}); // Chrome on Android: must not throw
  delete globalThis.Notification;
}

assert.equal(clock(0), '0:00'); assert.equal(clock(75.9), '1:15'); assert.equal(clock(3725), '1:02:05'); assert.equal(clock(-3), '0:00');

console.log('ALL CHECKS PASSED');
