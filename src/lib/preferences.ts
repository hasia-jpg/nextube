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

// ---- audio format, download subtitle languages, transcript formats ---------------------------------------

/** What the Download screen does with audio: nothing (keep the video), or audio only as MP3 or M4A. */
export const AUDIO_CHOICES = ['Off', 'MP3', 'M4A'] as const;
export type AudioChoice = (typeof AUDIO_CHOICES)[number];
export const DEFAULT_AUDIO: AudioChoice = 'Off';

/** The subtitle languages the Download screen offers; a saved default must be one of these. */
export const SUBTITLE_LANGUAGE_OPTIONS = ['en', 'en-US', 'es', 'de', 'ja'] as const;
export const DEFAULT_SUBTITLE_LANGUAGES: readonly string[] = ['en'];

/** The formats the Transcripts screen offers, in the order they are shown. */
export const TRANSCRIPT_FORMAT_OPTIONS = ['TXT', 'MD', 'JSON', 'SRT', 'VTT'] as const;
export const DEFAULT_TRANSCRIPT_FORMATS: readonly string[] = ['MD'];

const AUDIO_KEY = 'nextube.pref.audio';
const SUBTITLES_KEY = 'nextube.pref.subtitles';
const FORMATS_KEY = 'nextube.pref.formats';

export function isAudioChoice(value: unknown): value is AudioChoice {
  return typeof value === 'string' && (AUDIO_CHOICES as readonly string[]).includes(value);
}

export function getDefaultAudio(): AudioChoice {
  const stored = read(AUDIO_KEY);
  return isAudioChoice(stored) ? stored : DEFAULT_AUDIO;
}

export function setDefaultAudio(choice: AudioChoice): void {
  write(AUDIO_KEY, choice);
}

/**
 * A saved list of choices, kept only where each item is in {@code allowed}, without repeats and in the
 * order of {@code allowed}. Nothing saved, a damaged value or an empty result gives {@code fallback}.
 */
function readChoices(key: string, allowed: readonly string[], fallback: readonly string[]): string[] {
  const stored = read(key);
  if (stored) {
    try {
      const parsed: unknown = JSON.parse(stored);
      if (Array.isArray(parsed)) {
        const wanted = new Set(parsed.filter((v): v is string => typeof v === 'string'));
        const valid = allowed.filter((item) => wanted.has(item));
        if (valid.length > 0) return valid;
      }
    } catch {
      // a damaged value: fall through to the fallback
    }
  }
  return [...fallback];
}

export function getDefaultSubtitleLanguages(): string[] {
  return readChoices(SUBTITLES_KEY, SUBTITLE_LANGUAGE_OPTIONS, DEFAULT_SUBTITLE_LANGUAGES);
}

export function setDefaultSubtitleLanguages(languages: readonly string[]): void {
  write(SUBTITLES_KEY, JSON.stringify(languages));
}

export function getDefaultTranscriptFormats(): string[] {
  return readChoices(FORMATS_KEY, TRANSCRIPT_FORMAT_OPTIONS, DEFAULT_TRANSCRIPT_FORMATS);
}

export function setDefaultTranscriptFormats(formats: readonly string[]): void {
  write(FORMATS_KEY, JSON.stringify(formats));
}
