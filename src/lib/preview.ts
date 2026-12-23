/**
 * Reading a finished text file in the page instead of downloading it: transcripts, subtitles, notes, code
 * and CSV indexes. Only the first part of a file is fetched (a range request), so a big file is never
 * pulled in full, and the text is shown as plain text, never as HTML.
 */

/** Files with these endings are shown as text. */
export const PREVIEW_EXTENSIONS = [
  'txt', 'md', 'srt', 'vtt', 'csv', 'json', 'xml', 'yml', 'yaml', 'log',
  'java', 'py', 'js', 'ts', 'tsx', 'jsx', 'c', 'h', 'cpp', 'hpp', 'cs', 'go', 'rs', 'kt', 'rb', 'php', 'sh', 'sql',
] as const;

/** How much of a file is read for the preview. */
export const PREVIEW_LIMIT_BYTES = 200 * 1024;

/** A file bigger than this is not offered for preview at all (it would only show its first part). */
export const PREVIEW_MAX_FILE_BYTES = 5 * 1024 * 1024;

function extensionOf(name: string): string {
  const dot = name.lastIndexOf('.');
  return dot < 0 ? '' : name.slice(dot + 1).toLowerCase();
}

/** Whether to offer a "View" button for this file. */
export function isPreviewable(name: string, size: number): boolean {
  return (
    (PREVIEW_EXTENSIONS as readonly string[]).includes(extensionOf(name)) &&
    size > 0 &&
    size <= PREVIEW_MAX_FILE_BYTES
  );
}

export interface PreviewText {
  text: string;
  /** True when the file is longer than what is shown. */
  truncated: boolean;
}

/**
 * Turns the bytes read into text. When the file was cut off, a character split by the cut is dropped
 * instead of being shown as a replacement mark.
 */
export function decodePreview(bytes: ArrayBuffer | Uint8Array, truncated: boolean): PreviewText {
  let text = new TextDecoder('utf-8').decode(bytes); // a leading byte-order mark is removed by the decoder
  if (truncated && text.endsWith('\uFFFD')) text = text.slice(0, -1);
  return { text, truncated };
}

/**
 * Reads the start of a file from its signed link. Asks for the first {@link PREVIEW_LIMIT_BYTES} bytes; a
 * server that ignores the range and sends everything is cut at the same length here.
 */
export async function fetchPreview(url: string, fileSize: number, signal?: AbortSignal): Promise<PreviewText> {
  let response: Response;
  try {
    response = await fetch(url, { headers: { Range: `bytes=0-${PREVIEW_LIMIT_BYTES - 1}` }, signal });
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') throw error;
    throw new Error('Could not reach the server to read this file.');
  }
  if (response.status === 404 || response.status === 403 || response.status === 410) {
    throw new Error('This file is no longer available. It may have expired; reload the list.');
  }
  if (response.status !== 200 && response.status !== 206) {
    throw new Error(`The server could not send this file (${response.status}).`);
  }
  const all = new Uint8Array(await response.arrayBuffer());
  const cut = all.length > PREVIEW_LIMIT_BYTES ? all.subarray(0, PREVIEW_LIMIT_BYTES) : all;
  return decodePreview(cut, fileSize > cut.length);
}

/** More matches than this are not highlighted one by one; the count shows "1000+". */
export const MAX_MATCHES = 1000;

/**
 * Where the query occurs in the text, ignoring case, without overlapping. An empty or all-space query has
 * no matches. Stops at {@link MAX_MATCHES}.
 */
export function findMatches(text: string, query: string): number[] {
  const needle = query.trim().toLowerCase();
  if (!needle) return [];
  const haystack = text.toLowerCase();
  // Lower-casing changes the length of a few characters (such as "İ"), and then positions in the
  // lower-cased copy would not line up with the original text. In that rare case the search falls back to
  // matching the exact case, so that the highlighted pieces are always the right ones.
  const aligned = haystack.length === text.length;
  const source = aligned ? haystack : text;
  const target = aligned ? needle : query.trim();
  const starts: number[] = [];
  let from = 0;
  while (starts.length < MAX_MATCHES) {
    const at = source.indexOf(target, from);
    if (at < 0) break;
    starts.push(at);
    from = at + target.length;
  }
  return starts;
}

export interface Segment {
  text: string;
  /** The position of this piece in the list of matches, or -1 for text between matches. */
  match: number;
}

/** Cuts the text into plain pieces and matched pieces, in order, so each can be drawn on its own. */
export function splitByMatches(text: string, starts: readonly number[], length: number): Segment[] {
  const segments: Segment[] = [];
  let cursor = 0;
  starts.forEach((start, index) => {
    if (start > cursor) segments.push({ text: text.slice(cursor, start), match: -1 });
    segments.push({ text: text.slice(start, start + length), match: index });
    cursor = start + length;
  });
  if (cursor < text.length) segments.push({ text: text.slice(cursor), match: -1 });
  return segments;
}
