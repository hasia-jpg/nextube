/**
 * There are no accounts. Each browser makes a random id, keeps it in localStorage and sends it with
 * every request; the server only shows a person the jobs made with their own id. Treat the id like a
 * password: anyone who has it can see and control those jobs. Clearing site data starts a fresh
 * session, and the old jobs can no longer be reached.
 */
export const SESSION_HEADER = 'X-Nextube-Session';

const STORAGE_KEY = 'nextube.session';
/** The shape the server accepts. */
const VALID_ID = /^[A-Za-z0-9_-]{16,64}$/;

let current: string | null = null;

function createId(): string {
  const webCrypto = globalThis.crypto;
  if (webCrypto && typeof webCrypto.randomUUID === 'function') return webCrypto.randomUUID();
  if (webCrypto && typeof webCrypto.getRandomValues === 'function') {
    const bytes = webCrypto.getRandomValues(new Uint8Array(16));
    return Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
  }
  // An id made with Math.random could be guessed, and the id is what protects the jobs.
  throw new Error('This browser cannot create a secure session id.');
}

/** The id for this browser, created on first use. Falls back to memory when storage is blocked. */
export function getSessionId(): string {
  if (current) return current;
  try {
    const stored = globalThis.localStorage?.getItem(STORAGE_KEY);
    if (stored && VALID_ID.test(stored)) {
      current = stored;
      return current;
    }
  } catch {
    // storage unavailable (private mode, blocked): use an id that lives as long as the page
  }
  current = createId();
  try {
    globalThis.localStorage?.setItem(STORAGE_KEY, current);
  } catch {
    // not saved: the next visit starts a new session
  }
  return current;
}
