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
