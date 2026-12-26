import React, { useState } from 'react';
import {
  AlertCircle,
  ChevronDown,
  ChevronUp,
  FolderDown,
  Pause,
  Play,
  RotateCcw,
  Terminal,
  Trash2,
  X,
} from 'lucide-react';
import type { JobAction } from '../../lib/api';
import { JobState, NavRoute, QueueJob } from '../../types/nextube';
import type { WaitingLink } from '../../lib/useWaitingList';
import { JobFilesPanel } from './JobFilesPanel';
import {
  BadgeTone,
  Button,
  Chip,
  ChoiceGroup,
  EmptyState,
  ProgressBar,
  StatusBadge,
} from '../ui/Primitives';

interface QueueScreenProps {
  jobs: QueueJob[];
  /** Pause, resume, cancel or retry; the server decides what is allowed. */
  onJobAction: (id: string, action: JobAction) => void;
  /** Deletes a finished job and the files it produced. */
  onDeleteJob: (id: string) => void;
  onNavigate: (route: NavRoute) => void;
  /** Links from a batch that are not jobs yet. */
  waiting: { links: WaitingLink[]; note: string; remove: (id: string) => void; clear: () => void };
}

/** What the first button of a job does. A completed job has none. */
function mainAction(state: JobState): { action: JobAction; label: string; icon: typeof Pause } | null {
  if (state === 'running' || state === 'queued') return { action: 'pause', label: 'Pause', icon: Pause };
  if (state === 'paused') return { action: 'resume', label: 'Resume', icon: Play };
  if (state === 'completed') return null;
  return { action: 'retry', label: 'Retry', icon: RotateCcw };
}

export const QueueScreen: React.FC<QueueScreenProps> = ({
  jobs,
  onJobAction,
  onDeleteJob,
  onNavigate,
  waiting,
}) => {
  const [filter, setFilter] = useState<'all' | JobState>('all');
  const [expandedLogs, setExpandedLogs] = useState<Record<string, boolean>>({});
  const [expandedFiles, setExpandedFiles] = useState<Record<string, boolean>>({});

  const toggleLogs = (id: string) => {
    setExpandedLogs((prev) => ({ ...prev, [id]: !prev[id] }));
  };

  const toggleFiles = (id: string) => {
    setExpandedFiles((prev) => ({ ...prev, [id]: !prev[id] }));
  };

  const filtered = jobs.filter((j) => (filter === 'all' ? true : j.state === filter));

  const stateTone = (s: JobState): BadgeTone => {
    switch (s) {
      case 'running':
        return 'cyan';
      case 'queued':
        return 'neutral';
      case 'paused':
        return 'warning';
      case 'completed':
        return 'success';
      case 'failed':
        return 'error';
      case 'cancelled':
        return 'neutral';
    }
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl sm:text-2xl font-bold tracking-tight">Queue &amp; Progress</h1>
          <p className="text-xs sm:text-sm text-[var(--muted)] mt-0.5">
            Monitor live download and conversion jobs, inspect logs, or retry failed ones.
          </p>
        </div>
        <ChoiceGroup label="Show jobs">
          {(['all', 'running', 'queued', 'paused', 'completed', 'failed', 'cancelled'] as const).map((st) => (
            <Chip key={st} selected={filter === st} onClick={() => setFilter(st)}>
              {st.charAt(0).toUpperCase() + st.slice(1)}
            </Chip>
          ))}
        </ChoiceGroup>
      </div>

      {waiting.links.length > 0 && (
        <section aria-label="Links waiting to be added" className="tn-card p-4 sm:p-5 space-y-3">
          <div className="flex items-start justify-between gap-3">
            <div>
              <h2 className="text-sm font-semibold">
                {waiting.links.length} {waiting.links.length === 1 ? 'link' : 'links'} waiting
              </h2>
              <p className="text-xs text-[var(--muted)] mt-0.5">
                They are added one by one as jobs finish. Keep this page open.
              </p>
            </div>
            <Button variant="outline" size="sm" onClick={waiting.clear}>
              Remove all
            </Button>
          </div>
          {waiting.note && <p className="text-xs text-[var(--warning)]">{waiting.note}</p>}
          <ul className="divide-y divide-[var(--border)]">
            {waiting.links.map((link) => (
              <li key={link.id} className="flex items-center justify-between gap-3 py-1.5 text-xs font-mono">
                <span className="min-w-0 truncate">{link.url}</span>
                <button
                  type="button"
                  onClick={() => waiting.remove(link.id)}
                  aria-label={`Remove ${link.url}`}
                  className="p-1.5 rounded text-[var(--muted)] hover:text-[var(--text)] cursor-pointer tn-focus"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              </li>
            ))}
          </ul>
        </section>
      )}

      {filtered.length === 0 ? (
        <EmptyState
          icon={<Terminal className="w-6 h-6" />}
          title="No jobs in this filter"
          description="Paste a YouTube link in the top bar or open Download to queue a new job."
          action={
            <Button size="sm" onClick={() => onNavigate('download')}>
              Go to Download
            </Button>
          }
        />
      ) : (
        <div className="space-y-4">
          {filtered.map((job) => {
            const logsOpen = !!expandedLogs[job.id];
            const over = job.state === 'completed' || job.state === 'failed' || job.state === 'cancelled';
            const main = mainAction(job.state);
            const MainIcon = main?.icon;
            const titleId = `job-title-${job.id}`; // the buttons repeat in every card, so each names its job too
            return (
              <article key={job.id} aria-labelledby={titleId} className="tn-card p-4 sm:p-5 space-y-3.5">
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                  <div className="flex items-center gap-3 min-w-0">
                    {job.thumbnail && (
                      <img
                        src={job.thumbnail}
                        alt=""
                        className="w-16 h-10 rounded-lg object-cover border border-[var(--border)] shrink-0 hidden sm:block"
                      />
                    )}
                    <div className="min-w-0">
                      <div className="flex flex-wrap items-center gap-2">
                        <h2 id={titleId} className="text-sm sm:text-base font-semibold truncate">{job.title}</h2>
                        <StatusBadge tone={stateTone(job.state)} dot>
                          {job.state}
                        </StatusBadge>
                      </div>
                      <div className="text-xs font-mono text-[var(--muted)] mt-0.5">
                        {job.sourceType} · {job.formatLabel} · {job.createdAt}
                      </div>
                    </div>
                  </div>

                  {/* Action Controls */}
                  <div className="flex flex-wrap items-center gap-2 shrink-0">
                    {/* One button that changes, so the keyboard stays on it after Pause or Resume. */}
                    {main && MainIcon && (
                      <Button
                        variant="outline"
                        size="sm"
                        icon={<MainIcon className="w-3.5 h-3.5" />}
                        aria-describedby={titleId}
                        onClick={() => onJobAction(job.id, main.action)}
                      >
                        {main.label}
                      </Button>
                    )}
                    {over && (
                      <Button
                        variant={job.state === 'completed' ? 'secondary' : 'outline'}
                        size="sm"
                        icon={<FolderDown className="w-3.5 h-3.5" />}
                        aria-describedby={titleId}
                        aria-expanded={!!expandedFiles[job.id]}
                        onClick={() => toggleFiles(job.id)}
                      >
                        {expandedFiles[job.id] ? 'Hide files' : job.state === 'completed' ? 'Files' : 'Saved files'}
                      </Button>
                    )}
                    <Button
                      variant="ghost"
                      size="sm"
                      icon={<Trash2 className="w-3.5 h-3.5 text-[var(--error)]" />}
                      title={over ? 'Deletes the job and its files' : 'Stops the download'}
                      aria-describedby={titleId}
                      onClick={() => (over ? onDeleteJob(job.id) : onJobAction(job.id, 'cancel'))}
                    >
                      {over ? 'Delete' : 'Cancel'}
                    </Button>
                  </div>
                </div>

                {/* Progress Bar + Telemetry */}
                <div className="space-y-1.5">
                  <div className="flex items-center gap-3">
                    <ProgressBar
                      label={`Progress of ${job.title}`}
                      value={job.progress}
                      tone={
                        job.state === 'failed'
                          ? 'error'
                          : job.state === 'completed'
                            ? 'success'
                            : job.state === 'paused' || job.state === 'cancelled'
                              ? 'warning'
                              : 'cyan'
                      }
                    />
                    <span className="text-xs font-mono font-semibold w-10 text-right">
                      {job.progress}%
                    </span>
                  </div>
                  <div className="flex items-center justify-between text-[11px] font-mono text-[var(--muted)]">
                    <span>Speed: {job.speed}</span>
                    <span>ETA: {job.eta}</span>
                  </div>
                </div>

                {expandedFiles[job.id] && <JobFilesPanel jobId={job.id} />}

                {/* Plain-language failure reason & fix */}
                {job.state === 'failed' && job.failureReason && (
                  <div className="p-3 rounded-xl border border-[var(--error)]/40 bg-[var(--error)]/8 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                    <div className="flex items-start gap-2.5">
                      <AlertCircle className="w-4 h-4 text-[var(--error)] shrink-0 mt-0.5" />
                      <div className="text-xs space-y-0.5">
                        <div className="font-semibold text-[var(--text)]">{job.failureReason}</div>
                        <div className="text-[var(--muted)]">Fix: {job.failureFix}</div>
                      </div>
                    </div>
                    <Button
                      variant="outline"
                      size="sm"
                      onClick={() => onNavigate('settings')}
                    >
                      Add cookies
                    </Button>
                  </div>
                )}

                {/* Collapsible Monospace Log Console */}
                <div className="pt-1">
                  <button
                    type="button"
                    aria-describedby={titleId}
                    aria-expanded={logsOpen}
                    onClick={() => toggleLogs(job.id)}
                    className="inline-flex items-center gap-1.5 text-xs font-mono text-[var(--muted)] hover:text-[var(--text)] cursor-pointer"
                  >
                    <Terminal className="w-3.5 h-3.5 text-[var(--accent)]" />
                    {logsOpen ? 'Hide log console' : 'Show log console'}
                    {logsOpen ? (
                      <ChevronUp className="w-3.5 h-3.5" />
                    ) : (
                      <ChevronDown className="w-3.5 h-3.5" />
                    )}
                  </button>
                  {logsOpen && (
                    <div className="mt-2 p-3 rounded-lg bg-[var(--code-bg)] border border-[var(--border)] font-mono text-[11px] leading-relaxed space-y-1 overflow-x-auto">
                      {job.logs.map((line, i) => (
                        <div
                          key={i}
                          className={
                            line.includes('ERROR')
                              ? 'text-[var(--error)]'
                              : line.includes('[done]')
                                ? 'text-[var(--success)]'
                                : 'text-[var(--muted)]'
                          }
                        >
                          {line}
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              </article>
            );
          })}
        </div>
      )}
    </div>
  );
};
