import {
  DetectedUrlType,
  PlaylistVideoItem,
} from '../types/nextube';

export const THUMBNAILS = {
  code1:
    'https://images.unsplash.com/photo-1738255654134-1877cb984a8f?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3Nzg4Nzd8MHwxfHNlYXJjaHwxfHxwcm9ncmFtbWluZyUyMGNvZGUlMjBzY3JlZW4lMjBkYXJrJTIwbGFwdG9wfGVufDF8fHx8MTc5NDk1NzkyOHww&ixlib=rb-4.1.0&q=80&w=1080',
  code2:
    'https://images.unsplash.com/photo-1760670399462-f5e479452c27?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3Nzg4Nzd8MHwxfHNlYXJjaHwyfHxwcm9ncmFtbWluZyUyMGNvZGUlMjBzY3JlZW4lMjBkYXJrJTIwbGFwdG9wfGVufDF8fHx8MTc5NDk1NzkyOHww&ixlib=rb-4.1.0&q=80&w=1080',
  desk1:
    'https://images.unsplash.com/photo-1610563166150-b34df4f3bcd6?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3Nzg4Nzd8MHwxfHNlYXJjaHwxfHxzb2Z0d2FyZSUyMGRldmVsb3BlciUyMGRlc2slMjBtb25pdG9yJTIwbmVvbnxlbnwxfHx8fDE3OTQ5NTc5Mjh8MA&ixlib=rb-4.1.0&q=80&w=1080',
  desk2:
    'https://images.unsplash.com/photo-1607799279861-4dd421887fb3?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3Nzg4Nzd8MHwxfHNlYXJjaHwyfHxzb2Z0d2FyZSUyMGRldmVsb3BlciUyMGRlc2slMjBtb25pdG9yJTIwbmVvbnxlbnwxfHx8fDE3OTQ5NTc5Mjh8MA&ixlib=rb-4.1.0&q=80&w=1080',
  monitors:
    'https://images.unsplash.com/photo-1534972195531-d756b9bfa9f2?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3Nzg4Nzd8MHwxfHNlYXJjaHwzfHxzb2Z0d2FyZSUyMGRldmVsb3BlciUyMGRlc2slMjBtb25pdG9yJTIwbmVvbnxlbnwxfHx8fDE3OTQ5NTc5Mjh8MA&ixlib=rb-4.1.0&q=80&w=1080',
  keyboard:
    'https://images.unsplash.com/photo-1571171637578-41bc2dd41cd2?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3Nzg4Nzd8MHwxfHNlYXJjaHw1fHxzb2Z0d2FyZSUyMGRldmVsb3BlciUyMGRlc2slMjBtb25pdG9yJTIwbmVvbnxlbnwxfHx8fDE3OTQ5NTc5Mjh8MA&ixlib=rb-4.1.0&q=80&w=1080',
  audio:
    'https://images.unsplash.com/photo-1619551964399-dad708b59b8b?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3Nzg4Nzd8MHwxfHNlYXJjaHw1fHxwcm9ncmFtbWluZyUyMGNvZGUlMjBzY3JlZW4lMjBkYXJrJTIwbGFwdG9wfGVufDF8fHx8MTc5NDk1NzkyOHww&ixlib=rb-4.1.0&q=80&w=1080',
  avatar:
    'https://images.unsplash.com/photo-1571059315340-08a148d5c412?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3Nzg4Nzd8MHwxfHNlYXJjaHwxfHxkZXZlbG9wZXIlMjBwb3J0cmFpdCUyMHN0dWRpbyUyMG1pbmltYWx8ZW58MXx8fHwxNzk0OTU3OTI5fDA&ixlib=rb-4.1.0&q=80&w=1080',
};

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
  'https://www.youtube.com/playlist?list=PLZPZq0r_RZOMhCAyywfnYLlrjiVOkdAI1';

export const SAMPLE_PLAYLIST_VIDEOS: PlaylistVideoItem[] = [
  {
    id: 'v1',
    index: 1,
    title: '01. Java Full Course Setup & JDK 21',
    duration: '14:22',
    publishedAt: '2025-01-08',
    sizeEstimate: '184 MB',
    hasCaptions: true,
    alreadyDownloaded: true,
    thumbnail: THUMBNAILS.code1,
  },
  {
    id: 'v2',
    index: 2,
    title: '02. Variables, Primitives & Memory Layout',
    duration: '18:05',
    publishedAt: '2025-01-10',
    sizeEstimate: '231 MB',
    hasCaptions: true,
    thumbnail: THUMBNAILS.desk1,
  },
  {
    id: 'v3',
    index: 3,
    title: '03. Object-Oriented Programming & Inheritance',
    duration: '26:40',
    publishedAt: '2025-01-12',
    sizeEstimate: '342 MB',
    hasCaptions: true,
    thumbnail: THUMBNAILS.code2,
  },
  {
    id: 'v4',
    index: 4,
    title: '04. Generics, Collections & Streams API',
    duration: '31:18',
    publishedAt: '2025-01-15',
    sizeEstimate: '410 MB',
    hasCaptions: true,
    thumbnail: THUMBNAILS.monitors,
  },
  {
    id: 'v5',
    index: 5,
    title: '05. Multithreading & Virtual Threads (Project Loom)',
    duration: '24:51',
    publishedAt: '2025-01-18',
    sizeEstimate: '318 MB',
    hasCaptions: false,
    thumbnail: THUMBNAILS.desk2,
  },
  {
    id: 'v6',
    index: 6,
    title: 'Java 21 Pattern Matching in 60 Seconds #shorts',
    duration: '00:58',
    publishedAt: '2025-01-20',
    sizeEstimate: '14 MB',
    hasCaptions: true,
    isShort: true,
    thumbnail: THUMBNAILS.keyboard,
  },
  {
    id: 'v7',
    index: 7,
    title: 'Live Q&A: Building a CLI Tool in Java',
    duration: '54:12',
    publishedAt: '2025-01-22',
    sizeEstimate: '690 MB',
    hasCaptions: true,
    isLive: true,
    thumbnail: THUMBNAILS.code1,
  },
];
