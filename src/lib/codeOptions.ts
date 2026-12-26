import type { CreateJobPayload } from '../types/nextube';

/** What the Code Extractor screen holds when the person presses "Add to queue". */
export interface CodeFormState {
  source: { url: string; title: string; thumbnail: string };
  /** The ticked videos, in list order. */
  videos: { id: string; title: string }[];
  /** "auto", "java", "python", "javascript" or "c++". */
  language: string;
  wrapInClass: boolean;
  searchComments: boolean;
  /** Also save the linked public GitHub repositories as ZIP files. Off unless the person ticks it. */
  downloadRepos?: boolean;
  /** Look for code in the video picture when the text has none. Off unless the person ticks it. */
  readScreen?: boolean;
  /** Text from the input boxes; anything that is not a whole number is left to the server's default. */
  minLines: string;
  delayMs: string;
  retries: string;
}

/** The server reads the picture of at most this many videos in one job. */
export const MAX_SCREEN_VIDEOS = 10;

export const CODE_LANGUAGES = [
  { value: 'auto', label: 'Auto-detect' },
  { value: 'java', label: 'Java' },
  { value: 'python', label: 'Python' },
  { value: 'javascript', label: 'JavaScript' },
  { value: 'c++', label: 'C++' },
] as const;

function wholeNumber(text: string): number | undefined {
  const trimmed = text.trim();
  return /^\d{1,7}$/.test(trimmed) ? parseInt(trimmed, 10) : undefined;
}

/** Builds the request for a code job. The server clamps the numbers into its own limits. */
export function buildCodePayload(form: CodeFormState): CreateJobPayload {
  const minCodeLines = wholeNumber(form.minLines);
  const delayMillis = wholeNumber(form.delayMs);
  const retries = wholeNumber(form.retries);
  return {
    type: 'code',
    url: form.source.url,
    title: form.source.title,
    thumbnail: form.source.thumbnail || undefined,
    videoIds: form.videos.map((v) => v.id),
    videoTitles: form.videos.map((v) => v.title),
    code: {
      language: CODE_LANGUAGES.some((l) => l.value === form.language) ? form.language : 'auto',
      wrapInClass: form.wrapInClass,
      searchComments: form.searchComments,
      ...(form.downloadRepos ? { downloadRepos: true } : {}),
      ...(form.readScreen ? { readScreen: true } : {}),
      ...(minCodeLines !== undefined ? { minCodeLines } : {}),
      ...(delayMillis !== undefined ? { delayMillis } : {}),
      ...(retries !== undefined ? { retries } : {}),
    },
  };
}
