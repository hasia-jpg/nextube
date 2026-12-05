import type { DownloadOptionsPayload } from '../types/nextube';

/** The Download screen's controls, as the screen holds them. */
export interface DownloadFormState {
  kind: 'video' | 'playlist' | 'channel';
  quality: 'Best' | '1080p' | '720p' | '480p' | '360p';
  audioOnly: 'Off' | 'MP3' | 'M4A';
  subLangs: string[];
  subMode: 'manual' | 'auto';
  embedCover: boolean;
  embedChapters: boolean;
  embedTags: boolean;
  includeShorts: boolean;
  includeLive: boolean;
  skipDownloaded: boolean;
  /** "Unlimited", "10 MB/s", ... */
  speedLimit: string;
  retryPasses: string;
  rangeStart: string;
  rangeEnd: string;
  /** YYYY-MM-DD or empty */
  sinceDate: string;
  /** Ids of the videos ticked in the table. */
  selectedIds: string[];
}

/** {@code "10 MB/s" -> "10M"}, {@code "Unlimited"} (or anything else) {@code -> undefined}. */
export function speedLimitFromLabel(label: string): string | undefined {
  const match = /^(\d+(?:\.\d+)?)\s*(MB|KB)\/s$/i.exec(label.trim());
  if (!match) return undefined;
  return `${match[1]}${match[2].toUpperCase() === 'MB' ? 'M' : 'K'}`;
}

/**
 * Turns the screen's controls into the options the server expects. Anything left at its default is
 * left out, so the server's own defaults apply.
 *
 * "Embed cover art" has no option of its own on the server: cover art is embedded together with the
 * tags, so either toggle switches on `embedTags`.
 */
export function buildDownloadOptions(form: DownloadFormState): DownloadOptionsPayload {
  const options: DownloadOptionsPayload = {
    quality: form.quality.toLowerCase(),
    audioOnly: form.audioOnly !== 'Off',
    audioFormat: form.audioOnly === 'M4A' ? 'm4a' : 'mp3',
    subtitleLangs: form.audioOnly === 'Off' ? form.subLangs : [],
    includeAutoSubs: form.subMode === 'auto',
    embedChapters: form.embedChapters,
    embedTags: form.embedTags || form.embedCover,
    retryPasses: parseInt(form.retryPasses, 10) || 3,
    skipDownloaded: form.skipDownloaded,
    includeShorts: form.includeShorts,
    includeLive: form.includeLive,
  };

  const speed = speedLimitFromLabel(form.speedLimit);
  if (speed) options.speedLimit = speed;

  if (/^\d{4}-\d{2}-\d{2}$/.test(form.sinceDate)) options.sinceDate = form.sinceDate;

  if (form.kind !== 'video') {
    const start = Math.max(1, parseInt(form.rangeStart, 10) || 1);
    const parsedEnd = parseInt(form.rangeEnd, 10);
    const end = parsedEnd >= 1 ? Math.max(start, parsedEnd) : undefined;
    if (start > 1 || end !== undefined) {
      options.rangeStart = start;
      if (end !== undefined) options.rangeEnd = end;
    }
    options.selectedIds = form.selectedIds;
  }
  return options;
}
