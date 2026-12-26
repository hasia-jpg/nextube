import type { CreateJobPayload, InspectResult } from '../types/nextube';
import type { JobDto, JobFilesDto, JobStreamEvent } from './jobs';
// The .js ending is deliberate: Vite and TypeScript resolve it to session.ts, and the Node check script
// (pnpm check:lib) runs the compiled output, which needs the ending.
import { getSessionId, SESSION_HEADER } from './session.js';
import { ACCESS_HEADER, clearAccessCode, getAccessCode, notifyAccessRequired } from './access.js';

/**
 * A failed API call. `code` is the server's machine-readable reason ("private", "invalid_url",
 * "invalid_options", ...) or one of "network" and "unavailable" when the server could not be reached.
 */
export class ApiError extends Error {
  readonly code: string;
  readonly status: number;

  constructor(code: string, message: string, status: number) {
    super(message);
    this.name = 'ApiError';
    this.code = code;
    this.status = status;
  }
}

/**
 * Where the server lives. Empty (the default) means the same site: in development the Vite proxy
 * forwards /api to the Spring server, and on Vercel a rewrite in vercel.json does. Set VITE_API_URL to
 * call the server directly instead (it then needs CORS switched on for this site).
 */
export const API_BASE: string = (
  (import.meta as unknown as { env?: Record<string, string | undefined> }).env?.VITE_API_URL ?? ''
).replace(/\/+$/, '');

const UNREACHABLE = "Can't reach the NexTube server. Check that it is running on port 8080.";

/** What an answer that is not a success means. */
function failedCall(status: number, text: string): ApiError {
  let body: { code?: unknown; message?: unknown } | null = null;
  try {
    body = JSON.parse(text);
  } catch {
    // not JSON: the dev proxy answers like this when the server is down
  }
  if (body?.code === 'access_required') {
    // the site is closed and the code is missing or no longer right: forget it and show the gate
    clearAccessCode();
    notifyAccessRequired();
  }
  if (typeof body?.code === 'string') {
    return new ApiError(body.code, typeof body.message === 'string' ? body.message : `Request failed (${status})`, status);
  }
  if (status >= 500) return new ApiError('unavailable', UNREACHABLE, status);
  return new ApiError('error', `Request failed (${status})`, status);
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  let response: Response;
  const accessCode = getAccessCode();
  try {
    response = await fetch(API_BASE + path, {
      ...init,
      headers: {
        'Content-Type': 'application/json',
        [SESSION_HEADER]: getSessionId(),
        ...(accessCode ? { [ACCESS_HEADER]: accessCode } : {}),
        ...init?.headers,
      },
    });
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') throw error;
    throw new ApiError('network', UNREACHABLE, 0);
  }
  if (!response.ok) throw failedCall(response.status, await response.text().catch(() => ''));
  if (response.status === 204) return undefined as T; // nothing to read, for example after a delete
  return (await response.json()) as T;
}

/** Looks at a video, playlist or channel link without downloading anything. */
export function inspect(
  url: string,
  flags: { includeShorts?: boolean; includeLive?: boolean } = {},
  signal?: AbortSignal,
): Promise<InspectResult> {
  return request<InspectResult>('/api/inspect', {
    method: 'POST',
    body: JSON.stringify({ url, includeShorts: !!flags.includeShorts, includeLive: !!flags.includeLive }),
    signal,
  });
}

export function createJob(payload: CreateJobPayload): Promise<JobDto> {
  return request<JobDto>('/api/jobs', { method: 'POST', body: JSON.stringify(payload) });
}

/**
 * Sends a file from this computer. The server answers with a finished job that holds it. Uses XMLHttpRequest
 * because fetch cannot report how much has been sent. Aborting rejects with an "AbortError".
 */
export function uploadFile(file: File, onProgress: (percent: number) => void, signal: AbortSignal): Promise<JobDto> {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    xhr.open('POST', `${API_BASE}/api/uploads?name=${encodeURIComponent(file.name)}`);
    xhr.setRequestHeader('Content-Type', 'application/octet-stream');
    xhr.setRequestHeader(SESSION_HEADER, getSessionId());
    const accessCode = getAccessCode();
    if (accessCode) xhr.setRequestHeader(ACCESS_HEADER, accessCode);
    xhr.upload.onprogress = (e) => onProgress(e.total > 0 ? (e.loaded / e.total) * 100 : 0);
    xhr.onload = () =>
      xhr.status === 201 ? resolve(JSON.parse(xhr.responseText)) : reject(failedCall(xhr.status, xhr.responseText));
    xhr.onerror = () => reject(new ApiError('network', 'The upload was cut off. Check your connection and try again.', 0));
    xhr.onabort = () => reject(new DOMException('The upload was cancelled.', 'AbortError'));
    signal.addEventListener('abort', () => xhr.abort());
    xhr.send(file);
  });
}

export function listJobs(): Promise<JobDto[]> {
  return request<JobDto[]>('/api/jobs');
}

export function getJob(id: string): Promise<JobDto> {
  return request<JobDto>(`/api/jobs/${encodeURIComponent(id)}`);
}

/** The finished files of a job, each with a signed download link, and a link to all of them as a ZIP. */
export function listJobFiles(id: string): Promise<JobFilesDto> {
  return request<JobFilesDto>(`/api/jobs/${encodeURIComponent(id)}/files`);
}

/** One video whose transcript holds the phrase. `total` counts every match; `matches` has the first few. */
export interface TranscriptMatches {
  jobId: string;
  videoId: string;
  title: string;
  language: string;
  total: number;
  matches: { seconds: number; before: string; match: string; after: string }[];
}

export interface TranscriptSearchResult {
  /** How many transcripts were read. */
  searched: number;
  /** True when there were more transcripts than one search reads. */
  truncated: boolean;
  videos: TranscriptMatches[];
}

/** Looks for a phrase (2 to 100 characters) in every transcript this browser has made. */
export function searchTranscripts(query: string): Promise<TranscriptSearchResult> {
  return request<TranscriptSearchResult>(`/api/transcripts/search?q=${encodeURIComponent(query)}`);
}

/** Deletes a finished job and its files. The server refuses a job that is still running. */
export function deleteJob(id: string): Promise<void> {
  return request<void>(`/api/jobs/${encodeURIComponent(id)}`, { method: 'DELETE' });
}

/** A link from the server (such as a file's `url`) made usable from this page. */
export function serverUrl(path: string): string {
  return API_BASE + path;
}

/** What the server says about this browser's stored cookies.txt (never its content). */
export interface CookiesStatus {
  present: boolean;
  count: number | null;
  savedAt: string | null;
  expiresAt: string | null;
  /** Lines dropped on upload (other sites, malformed). Only set right after an upload. */
  ignored: number | null;
}

/** The largest cookies.txt the server accepts. */
export const MAX_COOKIES_BYTES = 512 * 1024;

export function getCookiesStatus(): Promise<CookiesStatus> {
  return request<CookiesStatus>('/api/cookies');
}

/** Sends the file's text as plain text. The server keeps only YouTube and Google cookies. */
export function uploadCookies(text: string): Promise<CookiesStatus> {
  return request<CookiesStatus>('/api/cookies', {
    method: 'PUT',
    headers: { 'Content-Type': 'text/plain; charset=utf-8' },
    body: text,
  });
}

export function deleteCookies(): Promise<void> {
  return request<void>('/api/cookies', { method: 'DELETE' });
}

export type JobAction = 'pause' | 'resume' | 'cancel' | 'retry';

export function jobAction(id: string, action: JobAction): Promise<JobDto> {
  return request<JobDto>(`/api/jobs/${encodeURIComponent(id)}/${action}`, { method: 'POST' });
}

export interface SystemStatus {
  ytDlpReady: boolean;
  ytDlpVersion: string | null;
  ffmpegReady: boolean;
  ffmpegVersion: string | null;
  denoReady: boolean;
  denoVersion: string | null;
  /** Reads code from the video picture. Optional: only that one setting needs it. */
  tesseractReady: boolean;
  tesseractVersion: string | null;
  /** The largest file that can be uploaded, in bytes; 0 means no limit. */
  maxUploadBytes: number;
}

/** Whether the site needs an access code, and whether the one this browser holds is accepted. */
export interface AccessStatus {
  required: boolean;
  granted: boolean;
}

export function getAccessStatus(): Promise<AccessStatus> {
  return request<AccessStatus>('/api/access');
}

/** Asks the server whether this code is accepted, without saving it. */
export function checkAccessCode(code: string): Promise<AccessStatus> {
  return request<AccessStatus>('/api/access', { headers: { [ACCESS_HEADER]: code.trim() } });
}

export function getSystemStatus(): Promise<SystemStatus> {
  return request<SystemStatus>('/api/system/status');
}

/**
 * Follows one job live. Browsers cannot set headers on an EventSource, so the session id (and the access
 * code, when the site has one) travel in the URL here. The first event is a snapshot, so a dropped connection that the browser
 * re-opens simply starts from a fresh snapshot. The server ends the stream when the job completes,
 * fails or is cancelled; close it from the handler at that point, or the browser will reconnect.
 *
 * @returns a function that closes the stream
 */
export function watchJob(
  id: string,
  onEvent: (event: JobStreamEvent) => void,
  onClosed?: () => void,
): () => void {
  const accessCode = getAccessCode();
  const access = accessCode ? `&access=${encodeURIComponent(accessCode)}` : '';
  const source = new EventSource(
    `${API_BASE}/api/jobs/${encodeURIComponent(id)}/events?session=${encodeURIComponent(getSessionId())}${access}`,
  );
  for (const type of ['snapshot', 'state', 'progress', 'log'] as const) {
    source.addEventListener(type, (message) => {
      try {
        const data = JSON.parse((message as MessageEvent<string>).data);
        onEvent(type === 'snapshot' ? { type, job: data as JobDto } : (data as JobStreamEvent));
      } catch {
        // ignore a damaged event; the next snapshot repairs the state
      }
    });
  }
  source.onerror = () => {
    if (source.readyState === EventSource.CLOSED) onClosed?.();
  };
  return () => source.close();
}
