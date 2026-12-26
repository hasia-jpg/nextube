import { useCallback, useEffect, useRef, useState } from 'react';
import { ApiError, inspect } from './api';
import { buildDownloadOptions, DownloadFormState } from './downloadOptions';
import { CreateJobPayload } from '../types/nextube';

/** The Download screen's settings without the parts that belong to one particular link. */
export type BatchSettings = Omit<DownloadFormState, 'kind' | 'rangeStart' | 'rangeEnd' | 'selectedIds'>;

export interface WaitingLink {
  id: string;
  url: string;
  settings: BatchSettings;
}

const STORAGE_KEY = 'nextube.waiting';
const RETRY_MS = 20_000;
/** YouTube itself is refusing: asking again soon makes it worse. */
const BLOCKED_RETRY_MS = 120_000;
const WAIT_CODES = ['limit_reached', 'rate_limited', 'blocked', 'network'];

/** Failures that say "not now" rather than "not this link". */
function isTemporary(error: unknown): error is ApiError {
  if (!(error instanceof ApiError)) return false;
  // "unavailable" is a removed video, or, with a 5xx status, a server that did not answer
  return WAIT_CODES.includes(error.code) || (error.code === 'unavailable' && error.status >= 500);
}

function load(): WaitingLink[] {
  try {
    const saved: unknown = JSON.parse(sessionStorage.getItem(STORAGE_KEY) ?? '[]');
    return Array.isArray(saved)
      ? saved.filter((l): l is WaitingLink => !!l && typeof l.url === 'string' && typeof l.id === 'string' && !!l.settings)
      : [];
  } catch {
    return [];
  }
}

async function payloadFor(link: WaitingLink): Promise<CreateJobPayload> {
  const { settings } = link;
  const result = await inspect(link.url, { includeShorts: settings.includeShorts, includeLive: settings.includeLive });
  const options = buildDownloadOptions({ ...settings, kind: result.kind, rangeStart: '1', rangeEnd: '', selectedIds: [] });
  delete options.selectedIds; // nobody ticked videos here: take the whole playlist, up to the server's limit
  return { url: result.url, title: result.title, thumbnail: result.thumbnail, options };
}

interface Options {
  /** Unfinished jobs; when it drops there may be room for the next link. */
  activeCount: number;
  addJob: (payload: CreateJobPayload) => Promise<void>;
  /** A link that cannot be downloaded at all. It is taken off the list. */
  onRefused: (url: string, reason: string) => void;
}

/**
 * Several links pasted at once. The server only takes a few unfinished jobs per person, so the links wait
 * here and are added one by one as there is room. The list survives a reload, but the page must stay open.
 */
export function useWaitingList({ activeCount, addJob, onRefused }: Options) {
  const [links, setLinks] = useState<WaitingLink[]>(load);
  /** Why the next link is not being added yet, in the server's words. */
  const [note, setNote] = useState('');
  const [retryIn, setRetryIn] = useState(0); // 0 = free to try
  const [turn, setTurn] = useState(0);
  const busy = useRef(false);
  const latest = useRef(links);
  latest.current = links;
  const prepared = useRef(new Map<string, CreateJobPayload>());
  const handlers = useRef({ addJob, onRefused });
  handlers.current = { addJob, onRefused };

  useEffect(() => {
    try {
      sessionStorage.setItem(STORAGE_KEY, JSON.stringify(links));
    } catch {
      // storage unavailable: the list lasts until the page is closed
    }
  }, [links]);

  const remove = useCallback((id: string) => {
    prepared.current.delete(id);
    setLinks((prev) => prev.filter((l) => l.id !== id));
  }, []);

  useEffect(() => {
    const next = links[0];
    if (!next || busy.current || retryIn > 0) return;
    busy.current = true;
    void (async () => {
      try {
        const payload = prepared.current.get(next.id) ?? (await payloadFor(next));
        prepared.current.set(next.id, payload);
        if (latest.current.some((l) => l.id === next.id)) {
          await handlers.current.addJob(payload);
        }
        setNote('');
        remove(next.id);
      } catch (error) {
        if (isTemporary(error)) {
          setNote(error.message);
          setRetryIn(error.code === 'blocked' ? BLOCKED_RETRY_MS : RETRY_MS);
        } else {
          remove(next.id);
          handlers.current.onRefused(next.url, error instanceof Error ? error.message : String(error));
        }
      } finally {
        busy.current = false;
        setTurn((n) => n + 1);
      }
    })();
  }, [links, retryIn, turn, remove]);

  useEffect(() => {
    if (retryIn === 0) return;
    const timer = setTimeout(() => setRetryIn(0), retryIn);
    return () => clearTimeout(timer);
  }, [retryIn]);

  // a job finished: try at once, unless it is YouTube that is refusing
  useEffect(() => {
    setRetryIn((current) => (current === BLOCKED_RETRY_MS ? current : 0));
  }, [activeCount]);

  const add = useCallback((urls: string[], settings: BatchSettings) => {
    setLinks((prev) => [
      ...prev,
      ...urls.map((url, i) => ({ id: `${Date.now()}-${i}`, url, settings })),
    ]);
  }, []);

  const clear = useCallback(() => {
    prepared.current.clear();
    setNote('');
    setLinks([]);
  }, []);

  return { links, note, add, remove, clear };
}
