import { vi } from 'vitest';
import type { InspectResult, PlaylistVideoItem } from '../types/nextube';

type Reply = { status?: number; body: unknown };
type Handler = (body: any, url: URL) => Reply;

/** Answers the app's calls in place of the backend. Keys look like "POST /api/jobs". */
export function fakeServer(handlers: Record<string, Handler>) {
  const calls: { key: string; body: any }[] = [];
  vi.stubGlobal('fetch', async (input: string, init: RequestInit = {}) => {
    const url = new URL(input, 'http://localhost');
    const key = `${init.method ?? 'GET'} ${url.pathname}`;
    const body = typeof init.body === 'string' ? JSON.parse(init.body) : undefined;
    calls.push({ key, body });
    const reply = handlers[key]?.(body, url) ?? { status: 404, body: { code: 'job_not_found', message: 'Not found.' } };
    return new Response(JSON.stringify(reply.body), {
      status: reply.status ?? 200,
      headers: { 'Content-Type': 'application/json' },
    });
  });
  return { to: (key: string) => calls.filter((c) => c.key === key).map((c) => c.body) };
}

export function video(id: string, title: string): PlaylistVideoItem {
  return { id, index: 1, title, duration: '3:20', publishedAt: '', sizeEstimate: '', hasCaptions: true, thumbnail: '' };
}

export function inspected(kind: InspectResult['kind'], items: PlaylistVideoItem[]): InspectResult {
  return {
    kind, url: 'https://www.youtube.com/watch?v=AAAAAAAAAAA', title: 'Course', channel: 'Teacher', thumbnail: '',
    itemCount: items.length, truncated: false, items,
  };
}

/** A job as the server sends it. */
export function serverJob(id: string, over: Record<string, unknown> = {}) {
  return {
    id, type: 'download', title: `Job ${id}`, sourceType: 'Video', sourceUrl: 'https://youtu.be/AAAAAAAAAAA',
    thumbnail: '', formatLabel: '1080p', state: 'running', progress: 10, speed: '', eta: '', failureReason: null,
    failureFix: null, logs: [], createdAt: new Date().toISOString(), finishedAt: null, ...over,
  };
}
