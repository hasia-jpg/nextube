import { DetectedUrlType } from '../types/nextube';

export function detectYoutubeUrlType(url: string): DetectedUrlType {
  const trimmed = url.trim().toLowerCase();
  if (!trimmed) return 'unknown';
  if (trimmed.includes('list=') || trimmed.includes('/playlist')) return 'playlist';
  if (trimmed.includes('/@') || trimmed.includes('/channel/') || trimmed.includes('/c/')) {
    return 'channel';
  }
  if (trimmed.includes('watch?v=') || trimmed.includes('youtu.be/') || trimmed.includes('/shorts/')) {
    return 'video';
  }
  return 'unknown';
}

export const SAMPLE_PLAYLIST_URL =
  'https://www.youtube.com/playlist?list=PLa1F2ddGya_8acrgoQr1fTeIuQtkSd6BW';
