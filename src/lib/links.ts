/** At most this many links are taken from one paste. */
export const MAX_BATCH_LINKS = 20;

const YOUTUBE_HOSTS = ['youtube.com', 'www.youtube.com', 'm.youtube.com', 'music.youtube.com', 'youtu.be'];

export interface ParsedLinks {
  /** YouTube links in the order given, repeats dropped, at most {@link MAX_BATCH_LINKS}. */
  links: string[];
  /** Lines with text but no YouTube link. */
  rejected: string[];
  /** Links left out because there were too many. */
  extra: number;
}

/** The token as a full link, or null when it is not one to YouTube. The server makes the final check. */
function asYoutubeLink(token: string): string | null {
  const text = token.replace(/^[<("']+|[>)"'.,;]+$/g, '');
  const full = /^https?:\/\//i.test(text) ? text : `https://${text}`;
  try {
    const url = new URL(full);
    return YOUTUBE_HOSTS.includes(url.hostname) && url.pathname.length > 1 ? full : null;
  } catch {
    return null;
  }
}

/** Reads several links from pasted text: one per line, or separated by spaces or commas. */
export function parseLinks(text: string): ParsedLinks {
  const found = new Set<string>();
  const rejected: string[] = [];
  for (const line of text.split(/\r?\n/)) {
    if (!line.trim()) continue;
    const links = line.split(/[\s,]+/).map(asYoutubeLink).filter((l): l is string => l !== null);
    if (links.length === 0) rejected.push(line.trim());
    links.forEach((link) => found.add(link));
  }
  const all = Array.from(found);
  return { links: all.slice(0, MAX_BATCH_LINKS), rejected, extra: Math.max(0, all.length - MAX_BATCH_LINKS) };
}
