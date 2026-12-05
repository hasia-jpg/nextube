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
  /** null when the server cannot tell without opening each video (playlist items). */
  hasCaptions: boolean | null;
  isShort?: boolean;
  isLive?: boolean;
  alreadyDownloaded?: boolean;
  thumbnail: string;
}

export type JobState = 'queued' | 'running' | 'paused' | 'completed' | 'failed' | 'cancelled';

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
  /** Shown as text, already formatted ("Just now", "5 min ago"). */
  createdAt: string;
  thumbnail: string;
}

/** What POST /api/inspect returns. */
export interface InspectResult {
  kind: 'video' | 'playlist' | 'channel';
  url: string;
  title: string;
  channel: string;
  thumbnail: string;
  /** Number of items in `items` (at most 500). */
  itemCount: number;
  /** True when the playlist or channel has more videos than `items` shows. */
  truncated: boolean;
  items: PlaylistVideoItem[];
}

/** Option names are the server's; every field is optional and has a default there. */
export interface DownloadOptionsPayload {
  quality?: string;
  audioOnly?: boolean;
  audioFormat?: string;
  subtitleLangs?: string[];
  includeAutoSubs?: boolean;
  embedChapters?: boolean;
  embedTags?: boolean;
  speedLimit?: string;
  retryPasses?: number;
  skipDownloaded?: boolean;
  selectedIds?: string[];
  rangeStart?: number;
  rangeEnd?: number;
  sinceDate?: string;
  includeShorts?: boolean;
  includeLive?: boolean;
}

/** Body of POST /api/jobs. */
export interface CreateJobPayload {
  url: string;
  title?: string;
  thumbnail?: string;
  options: DownloadOptionsPayload;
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
