import type { JobState, QueueJob } from '../types/nextube';

/** A job as the server sends it (GET /api/jobs, the SSE snapshot). */
export interface JobDto {
  id: string;
  title: string;
  sourceType: string;
  sourceUrl: string;
  formatLabel: string;
  progress: number;
  speed: string;
  eta: string;
  state: string;
  logs: string[];
  failureReason: string | null;
  failureFix: string | null;
  createdAt: string;
  finishedAt: string | null;
  thumbnail: string;
}

/** One finished file of a job. `url` is a signed link that works for a few minutes. */
export interface JobFileDto {
  /** Relative to the job's folder, with / between parts. */
  path: string;
  name: string;
  size: number;
  modifiedAt: string;
  url: string;
}

/** GET /api/jobs/{id}/files. `zipUrl` is null while there are no files. */
export interface JobFilesDto {
  files: JobFileDto[];
  zipUrl: string | null;
  totalSize: number;
}

/** What GET /api/jobs/{id}/events sends. The first event is always a snapshot. */
export type JobStreamEvent =
  | { type: 'snapshot'; job: JobDto }
  | { type: 'state'; jobId: string; state: string; progress: number }
  | { type: 'progress'; jobId: string; progress: number; speed: string; eta: string }
  | { type: 'log'; jobId: string; line: string };

/** The server keeps 500 lines per job; the browser does the same. */
export const MAX_LOG_LINES = 500;

const STATES: readonly JobState[] = ['queued', 'running', 'paused', 'completed', 'failed', 'cancelled'];
const SOURCE_TYPES = ['Video', 'Playlist', 'Channel', 'Transcript', 'Convert', 'Upload'] as const;

export function isJobState(value: string): value is JobState {
  return (STATES as readonly string[]).includes(value);
}

/** Completed, failed or cancelled: nothing more will happen unless the person retries. */
export function isTerminal(state: string): boolean {
  return state === 'completed' || state === 'failed' || state === 'cancelled';
}

/** "Just now", "5 min ago", "3 h ago", "2 d ago", then the date. Unreadable input is returned as is. */
export function formatCreatedAt(iso: string, now: number = Date.now()): string {
  const time = Date.parse(iso);
  if (Number.isNaN(time)) return iso;
  const seconds = Math.max(0, Math.round((now - time) / 1000));
  if (seconds < 45) return 'Just now';
  const minutes = Math.round(seconds / 60);
  if (minutes < 60) return `${minutes} min ago`;
  const hours = Math.round(minutes / 60);
  if (hours < 24) return `${hours} h ago`;
  const days = Math.round(hours / 24);
  if (days < 7) return `${days} d ago`;
  return new Date(time).toISOString().slice(0, 10);
}

/** Percentages are shown with at most one decimal. */
function roundProgress(value: number): number {
  return Math.round(Math.min(100, Math.max(0, value)) * 10) / 10;
}

export function mapJob(dto: JobDto, now: number = Date.now()): QueueJob {
  const sourceType = (SOURCE_TYPES as readonly string[]).includes(dto.sourceType)
    ? (dto.sourceType as QueueJob['sourceType'])
    : 'Video';
  return {
    id: dto.id,
    title: dto.title,
    sourceType,
    sourceUrl: dto.sourceUrl,
    formatLabel: dto.formatLabel,
    progress: roundProgress(dto.progress),
    speed: dto.speed,
    eta: dto.eta,
    state: isJobState(dto.state) ? dto.state : 'failed',
    logs: dto.logs,
    failureReason: dto.failureReason ?? undefined,
    failureFix: dto.failureFix ?? undefined,
    createdAt: formatCreatedAt(dto.createdAt, now),
    thumbnail: dto.thumbnail,
  };
}

/** Replaces the job with the same id, or puts a new one first (newest first, like the server). */
export function upsertJob(jobs: QueueJob[], job: QueueJob): QueueJob[] {
  return jobs.some((j) => j.id === job.id)
    ? jobs.map((j) => (j.id === job.id ? job : j))
    : [job, ...jobs];
}

/**
 * Applies one live event. Events for jobs the list does not know are ignored (a snapshot adds them).
 * A state event carries only the state and progress, so for failed jobs the reason and fix arrive
 * with the refetch that follows a terminal state.
 */
export function applyJobEvent(jobs: QueueJob[], event: JobStreamEvent, now: number = Date.now()): QueueJob[] {
  if (event.type === 'snapshot') {
    return upsertJob(jobs, mapJob(event.job, now));
  }
  return jobs.map((job) => {
    if (job.id !== event.jobId) return job;
    switch (event.type) {
      case 'state':
        return {
          ...job,
          state: isJobState(event.state) ? event.state : job.state,
          progress: roundProgress(event.progress),
        };
      case 'progress':
        return { ...job, progress: roundProgress(event.progress), speed: event.speed, eta: event.eta };
      case 'log': {
        const logs = [...job.logs, event.line];
        return { ...job, logs: logs.length > MAX_LOG_LINES ? logs.slice(-MAX_LOG_LINES) : logs };
      }
    }
  });
}
