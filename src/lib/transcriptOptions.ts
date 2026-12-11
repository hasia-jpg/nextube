import type { CreateJobPayload } from '../types/nextube';

/** What the Transcripts screen holds when the person presses "Add to queue". */
export interface TranscriptFormState {
  source: { url: string; title: string; thumbnail: string };
  /** The ticked videos, in list order. */
  videos: { id: string; title: string }[];
  /** "TXT", "MD", "JSON", "SRT" or "VTT" (case does not matter). */
  formats: string[];
  /** In priority order. */
  languages: string[];
  anyLanguage: boolean;
  timestamps: boolean;
  combine: boolean;
  /** Text from the input boxes; anything that is not a whole number is left to the server's default. */
  delayMs: string;
  retries: string;
}

/** The same rule the server applies: "en", "pt-BR", "zh-Hans-CN"; at most three parts. */
export function isLanguageCode(code: string): boolean {
  return /^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8}){0,2}$/.test(code.trim());
}

function wholeNumber(text: string): number | undefined {
  const trimmed = text.trim();
  return /^\d{1,7}$/.test(trimmed) ? parseInt(trimmed, 10) : undefined;
}

/** Builds the request for a transcript job. The server clamps delay and retries into its own limits. */
export function buildTranscriptPayload(form: TranscriptFormState): CreateJobPayload {
  const delayMillis = wholeNumber(form.delayMs);
  const retries = wholeNumber(form.retries);
  return {
    type: 'transcript',
    url: form.source.url,
    title: form.source.title,
    thumbnail: form.source.thumbnail || undefined,
    videoIds: form.videos.map((v) => v.id),
    videoTitles: form.videos.map((v) => v.title),
    transcript: {
      formats: form.formats.map((f) => f.toLowerCase()),
      languages: form.languages.filter(isLanguageCode).map((l) => l.trim()),
      anyLanguage: form.anyLanguage,
      timestamps: form.timestamps,
      combine: form.combine,
      ...(delayMillis !== undefined ? { delayMillis } : {}),
      ...(retries !== undefined ? { retries } : {}),
    },
  };
}
