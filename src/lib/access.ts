/**
 * The optional access code. When the server is started with NEXTUBE_ACCESS_CODE, every API call must carry
 * it. The visitor types it once; it is kept in localStorage (or in memory when storage is blocked) and
 * sent as a header with each request. It is the site's shared password, not a personal account.
 */
export const ACCESS_HEADER = 'X-Nextube-Access';

/** Fired on `globalThis` when the server says a code is needed (or the one held was refused). */
export const ACCESS_REQUIRED_EVENT = 'nextube:access-required';

const STORAGE_KEY = 'nextube.access';

let current: string | null = null;

/** The code held for this browser, or null. */
export function getAccessCode(): string | null {
  if (current) return current;
  try {
    const stored = globalThis.localStorage?.getItem(STORAGE_KEY);
    if (stored) {
      current = stored;
      return current;
    }
  } catch {
    // storage unavailable: fall back to what this page holds in memory
  }
  return null;
}

/** Remembers a code the server accepted. */
export function setAccessCode(code: string): void {
  current = code.trim() || null;
  try {
    if (current) globalThis.localStorage?.setItem(STORAGE_KEY, current);
    else globalThis.localStorage?.removeItem(STORAGE_KEY);
  } catch {
    // not saved: the visitor will be asked again on the next visit
  }
}

/** Forgets the code (it was wrong, or the server's code changed). */
export function clearAccessCode(): void {
  setAccessCode('');
}

/** Tells the page the gate must be shown again. Safe where there is no window (the Node checks). */
export function notifyAccessRequired(): void {
  try {
    globalThis.dispatchEvent?.(new Event(ACCESS_REQUIRED_EVENT));
  } catch {
    // nothing is listening
  }
}
