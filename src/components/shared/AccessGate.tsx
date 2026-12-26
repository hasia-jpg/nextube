import React, { useCallback, useEffect, useState } from 'react';
import { Lock } from 'lucide-react';
import { Banner, Button } from '../ui/Primitives';
import { ACCESS_REQUIRED_EVENT, setAccessCode } from '../../lib/access';
import { ApiError, checkAccessCode, getAccessStatus } from '../../lib/api';

type Phase = 'checking' | 'open' | 'locked';

/** The saved theme, applied before App mounts so the gate is not shown in the wrong colours. */
function applySavedTheme(): void {
  let theme: 'light' | 'dark' = 'dark';
  try {
    const saved = localStorage.getItem('nextube-theme');
    if (saved === 'light' || saved === 'dark') theme = saved;
    else if (window.matchMedia?.('(prefers-color-scheme: light)').matches) theme = 'light';
  } catch {
    // storage unavailable: keep the dark default
  }
  const root = document.documentElement;
  root.setAttribute('data-theme', theme);
  root.classList.toggle('dark', theme === 'dark');
}

/**
 * Wraps the whole app. When the server has an access code it asks for it before anything else loads;
 * on an open site it shows nothing and the app appears at once. If the server cannot be reached the app
 * is shown anyway, so its own screens can explain what is wrong.
 */
export const AccessGate: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [phase, setPhase] = useState<Phase>('checking');
  const [attempt, setAttempt] = useState(0); // remounts the app after a successful unlock so it reloads its data
  const [code, setCode] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    applySavedTheme();
    let cancelled = false;
    getAccessStatus()
      .then((status) => {
        if (!cancelled) setPhase(status.required && !status.granted ? 'locked' : 'open');
      })
      .catch((e: unknown) => {
        if (cancelled) return;
        if (e instanceof ApiError && e.code === 'rate_limited') {
          setError(e.message);
          setPhase('locked');
        } else {
          setPhase('open');
        }
      });
    return () => {
      cancelled = true;
    };
  }, []);

  // any later call the server refuses for want of the code brings the gate back
  useEffect(() => {
    const show = () => setPhase('locked');
    globalThis.addEventListener(ACCESS_REQUIRED_EVENT, show);
    return () => globalThis.removeEventListener(ACCESS_REQUIRED_EVENT, show);
  }, []);

  const submit = useCallback(
    async (event: React.FormEvent) => {
      event.preventDefault();
      if (!code.trim() || busy) return;
      setBusy(true);
      setError(null);
      try {
        const status = await checkAccessCode(code);
        if (status.granted) {
          setAccessCode(code);
          setCode('');
          setAttempt((n) => n + 1);
          setPhase('open');
        } else {
          setError("That code isn't right. Check it and try again.");
        }
      } catch (e) {
        setError(e instanceof Error ? e.message : String(e));
      } finally {
        setBusy(false);
      }
    },
    [code, busy],
  );

  if (phase === 'checking') {
    return (
      <div
        role="status"
        className="min-h-screen flex items-center justify-center bg-[var(--bg)] text-[var(--muted)] text-sm"
      >
        Loading…
      </div>
    );
  }

  if (phase === 'open') {
    return <React.Fragment key={attempt}>{children}</React.Fragment>;
  }

  return (
    <main className="min-h-screen flex items-center justify-center bg-[var(--bg)] text-[var(--text)] px-4">
      <form
        onSubmit={submit}
        className="w-full max-w-sm rounded-xl border border-[var(--border)] bg-[var(--surface)] p-6 space-y-4"
      >
        <div className="flex items-center gap-2">
          <Lock className="w-5 h-5 text-[var(--accent)]" aria-hidden="true" />
          <h1 className="text-lg font-semibold">Access code needed</h1>
        </div>
        <p className="text-sm text-[var(--muted)]">
          This Nextube server is private. Enter the access code you were given to continue.
        </p>
        <div>
          <label htmlFor="access-code" className="sr-only">
            Access code
          </label>
          <input
            id="access-code"
            type="password"
            autoComplete="current-password"
            autoFocus
            value={code}
            onChange={(e) => setCode(e.target.value)}
            placeholder="Access code"
            className="tn-input w-full px-3 py-2.5 text-sm"
          />
        </div>
        {error && <Banner tone="error" title="Could not unlock" description={error} />}
        <Button type="submit" className="w-full" disabled={busy || !code.trim()}>
          {busy ? 'Checking…' : 'Unlock'}
        </Button>
      </form>
    </main>
  );
};
