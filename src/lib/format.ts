/** {@code 1536 -> "1.5 KB"}, {@code 5368709120 -> "5.0 GB"}. Not a number, or negative: an em dash. */
export function formatBytes(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes < 0) return '—';
  if (bytes < 1024) return `${Math.round(bytes)} B`;
  const units = ['KB', 'MB', 'GB', 'TB'];
  let value = bytes / 1024;
  let unit = 0;
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024;
    unit += 1;
  }
  return `${value < 10 ? value.toFixed(1) : Math.round(value)} ${units[unit]}`;
}

/** How long until an ISO time, for people: "23 h", "45 min", "under a minute", or "expired". */
export function timeLeft(iso: string, now: number = Date.now()): string {
  const target = Date.parse(iso);
  if (Number.isNaN(target)) return '';
  const minutes = Math.floor((target - now) / 60_000);
  if (target - now <= 0) return 'expired';
  if (minutes < 1) return 'under a minute';
  if (minutes < 60) return `${minutes} min`;
  return `${Math.floor(minutes / 60)} h`;
}

/** Seconds as a position in a video: {@code 75 -> "1:15"}, {@code 3725 -> "1:02:05"}. */
export function clock(seconds: number): string {
  const total = Math.max(0, Math.floor(seconds));
  const h = Math.floor(total / 3600);
  const m = Math.floor((total % 3600) / 60);
  const s = String(total % 60).padStart(2, '0');
  return h > 0 ? `${h}:${String(m).padStart(2, '0')}:${s}` : `${m}:${s}`;
}

/** {@code (1, 'job', 'jobs') -> "1 job"}, {@code (3, 'job', 'jobs') -> "3 jobs"}. */
export function countLabel(count: number, one: string, many: string): string {
  return `${count} ${count === 1 ? one : many}`;
}

/** What to say while a pasted link is read. Errors are left out: their banner is read out by itself. */
export function inspectStatusText(
  state: { status: 'idle' | 'loading' | 'error' } | { status: 'ready'; result: { itemCount: number; title: string } },
): string {
  if (state.status === 'loading') return 'Reading the link…';
  if (state.status !== 'ready') return '';
  return `Found ${countLabel(state.result.itemCount, 'video', 'videos')} in ${state.result.title}`;
}
