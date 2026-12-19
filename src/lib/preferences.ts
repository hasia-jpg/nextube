import { isLanguageCode } from './transcriptOptions.js';

/**
 * The few defaults a visitor can set in Settings. They live in this browser only (there are no accounts)
 * and only fill in the starting value of a form; the visitor can still change it per download.
 */
export const VIDEO_QUALITIES = ['Best', '1080p', '720p', '480p', '360p'] as const;
export type VideoQuality = (typeof VIDEO_QUALITIES)[number];

export const DEFAULT_QUALITY: VideoQuality = '1080p';
export const DEFAULT_LANGUAGES: readonly string[] = ['en', 'en-US'];

const QUALITY_KEY = 'nextube.pref.quality';
const LANGUAGES_KEY = 'nextube.pref.languages';

function read(key: string): string | null {
  try {
    return globalThis.localStorage?.getItem(key) ?? null;
  } catch {
    return null; // storage blocked: use the built-in defaults
  }
}

function write(key: string, value: string): void {
  try {
    globalThis.localStorage?.setItem(key, value);
  } catch {
    // not saved; the choice lasts until the page is closed
  }
}

export function isVideoQuality(value: unknown): value is VideoQuality {
  return typeof value === 'string' && (VIDEO_QUALITIES as readonly string[]).includes(value);
}

/** The saved default video quality, or 1080p when none is saved or the saved value is not valid. */
export function getDefaultQuality(): VideoQuality {
  const stored = read(QUALITY_KEY);
  return isVideoQuality(stored) ? stored : DEFAULT_QUALITY;
}

export function setDefaultQuality(quality: VideoQuality): void {
  write(QUALITY_KEY, quality);
}

/** The saved subtitle and transcript languages. Anything that is not a language code is dropped; an empty result falls back to the defaults. */
export function getPreferredLanguages(): string[] {
  const stored = read(LANGUAGES_KEY);
  if (stored) {
    try {
      const parsed: unknown = JSON.parse(stored);
      if (Array.isArray(parsed)) {
        const valid = Array.from(
          new Set(parsed.filter((l): l is string => typeof l === 'string' && isLanguageCode(l)).map((l) => l.trim())),
        );
        if (valid.length > 0) return valid;
      }
    } catch {
      // a damaged value: fall through to the defaults
    }
  }
  return [...DEFAULT_LANGUAGES];
}

export function setPreferredLanguages(languages: readonly string[]): void {
  write(LANGUAGES_KEY, JSON.stringify(languages));
}
