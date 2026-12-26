export type NavRoute =
  | 'landing'
  | 'dashboard'
  | 'download'
  | 'transcripts'
  | 'code-extractor'
  | 'convert'
  | 'queue'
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
  sourceType: 'Video' | 'Playlist' | 'Channel' | 'Transcript' | 'Convert' | 'Upload';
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
  embedCover?: boolean;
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
/** Settings of a transcript job; anything left out takes the server's default. */
export interface TranscriptSettingsPayload {
  formats?: string[];
  languages?: string[];
  anyLanguage?: boolean;
  timestamps?: boolean;
  combine?: boolean;
  delayMillis?: number;
  retries?: number;
}

/** Settings of a code job; anything left out takes the server's default. */
export interface CodeSettingsPayload {
  language?: string;
  wrapInClass?: boolean;
  searchComments?: boolean;
  downloadRepos?: boolean;
  readScreen?: boolean;
  minCodeLines?: number;
  delayMillis?: number;
  retries?: number;
}

/** Settings of a convert job. */
export interface ConvertSettingsPayload {
  format?: string;
  audioKbps?: number;
  videoQuality?: string;
}

export interface CreateJobPayload {
  /** Omitted means "download". */
  type?: 'download' | 'transcript' | 'code' | 'convert';
  url: string;
  title?: string;
  thumbnail?: string;
  /** For a download job. */
  options?: DownloadOptionsPayload;
  /** For a transcript job: the videos to fetch, and their titles in the same order. */
  videoIds?: string[];
  videoTitles?: string[];
  transcript?: TranscriptSettingsPayload;
  /** For a code job. */
  code?: CodeSettingsPayload;
  /** For a convert job: the finished job whose files are converted, and the files (relative paths). */
  sourceJobId?: string;
  files?: string[];
  convert?: ConvertSettingsPayload;
}

export interface ToastMessage {
  id: string;
  title: string;
  description?: string;
  variant: 'info' | 'success' | 'warning' | 'error';
}
