export type NavRoute =
  | 'landing'
  | 'dashboard'
  | 'download'
  | 'transcripts'
  | 'code-extractor'
  | 'convert'
  | 'library'
  | 'queue'
  | 'history'
  | 'settings'
  | 'design-system';

export type ThemeMode = 'dark' | 'light';

export type DetectedUrlType = 'video' | 'playlist' | 'channel' | 'unknown';

export interface PlaylistVideoItem {
  id: string;
  index: number;
  title: string;
  duration: string;
  publishedAt: string;
  sizeEstimate: string;
  hasCaptions: boolean;
  isShort?: boolean;
  isLive?: boolean;
  alreadyDownloaded?: boolean;
  thumbnail: string;
}

export type JobState = 'queued' | 'running' | 'paused' | 'completed' | 'failed';

export interface QueueJob {
  id: string;
  title: string;
  sourceType: 'Video' | 'Playlist' | 'Channel' | 'Transcript' | 'Convert';
  sourceUrl: string;
  formatLabel: string;
  progress: number;
  speed: string;
  eta: string;
  state: JobState;
  logs: string[];
  failureReason?: string;
  failureFix?: string;
  createdAt: string;
  thumbnail: string;
}

export type TranscriptStatus =
  | 'ok'
  | 'cached'
  | 'no captions'
  | 'blocked'
  | 'age restricted'
  | 'error';

export interface TranscriptCue {
  time: string;
  seconds: number;
  text: string;
}

export interface TranscriptVideoResult {
  id: string;
  title: string;
  duration: string;
  language: string;
  status: TranscriptStatus;
  wordCount: number;
  cues: TranscriptCue[];
}

export type CodeSource = 'Description' | 'Pinned comment' | 'Uploader comment';

export interface CodeExtractionItem {
  id: string;
  videoTitle: string;
  duration: string;
  language: 'Java' | 'Python' | 'JavaScript' | 'C++' | 'TypeScript';
  fileName: string;
  source: CodeSource | null;
  code: string;
  descriptionFallback: string;
  githubRepo?: {
    name: string;
    url: string;
    stars: string;
    description: string;
  };
}

export type MediaArtifactType = 'Video' | 'Audio' | 'Subtitles' | 'Transcript' | 'Code';

export interface LibraryFile {
  name: string;
  type: MediaArtifactType;
  size: string;
}

export interface LibraryItem {
  id: string;
  title: string;
  channel: string;
  folder: string;
  thumbnail: string;
  types: MediaArtifactType[];
  size: string;
  sizeMb: number;
  date: string;
  duration: string;
  files: LibraryFile[];
}

export interface HistoryItem {
  id: string;
  title: string;
  action: 'Download' | 'Transcript' | 'Code Extract' | 'Convert';
  status: 'completed' | 'failed' | 'partial';
  date: string;
  sourceUrl: string;
  details: string;
}

export interface ToastMessage {
  id: string;
  title: string;
  description?: string;
  variant: 'info' | 'success' | 'warning' | 'error';
}
