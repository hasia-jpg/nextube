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
