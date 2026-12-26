import React from 'react';
import {
  ArrowUpRight,
  CheckCircle2,
  Code2,
  Download,
  FileText,
  FolderOpen,
  HardDrive,
  ListOrdered,
  RefreshCw,
} from 'lucide-react';
import { NavRoute, QueueJob } from '../../types/nextube';
import { Button, ProgressBar, StatusBadge } from '../ui/Primitives';
import { useSystemStatus } from '../../lib/useSystemStatus';

interface DashboardScreenProps {
  jobs: QueueJob[];
  onNavigate: (route: NavRoute) => void;
}

export const DashboardScreen: React.FC<DashboardScreenProps> = ({
  jobs,
  onNavigate,
}) => {
  const system = useSystemStatus();
  const tools = system.phase === 'ready' ? system.status : null;
  const activeJobs = jobs.filter(
    (j) => j.state === 'running' || j.state === 'queued' || j.state === 'paused'
  );

  const readyJobs = jobs.filter((j) => j.state === 'completed');
  const failedJobs = jobs.filter((j) => j.state === 'failed');

  const stats = [
    {
      label: 'Active',
      value: String(activeJobs.length),
      sub: 'running, queued or paused',
      icon: Download,
      tone: 'text-[var(--accent)]',
    },
    {
      label: 'Ready to download',
      value: String(readyJobs.length),
      sub: 'finished in this browser',
      icon: FolderOpen,
      tone: 'text-[var(--success)]',
    },
    {
      label: 'Failed',
      value: String(failedJobs.length),
      sub: failedJobs.length ? 'open the Queue to retry' : 'nothing to fix',
      icon: RefreshCw,
      tone: 'text-[var(--secondary)]',
    },
    {
      label: 'Files kept for',
      value: '24 h',
      sub: 'after a job finishes',
      icon: HardDrive,
      tone: 'text-[var(--warning)]',
    },
  ];

  const quickActions: {
    label: string;
    desc: string;
    route: NavRoute;
    icon: React.ComponentType<{ className?: string }>;
    accent: string;
  }[] = [
    {
      label: 'Download Video / Playlist',
      desc: 'Quality, subtitles & range filters',
      route: 'download',
      icon: Download,
      accent: 'text-[var(--accent)]',
    },
    {
      label: 'Fetch Transcripts',
      desc: 'Batch captions to Markdown or SRT',
      route: 'transcripts',
      icon: FileText,
      accent: 'text-[var(--success)]',
    },
    {
      label: 'Extract Code',
      desc: 'Scan descriptions & pinned comments',
      route: 'code-extractor',
      icon: Code2,
      accent: 'text-[var(--secondary)]',
    },
    {
      label: 'Convert Media',
      desc: 'Transcode MP4, MP3, M4A, WebM',
      route: 'convert',
      icon: RefreshCw,
      accent: 'text-[var(--warning)]',
    },
  ];

  return (
    <div className="space-y-6">
      {/* Page Header + System Status */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl sm:text-2xl font-bold tracking-tight">Workspace Dashboard</h1>
          <p className="text-xs sm:text-sm text-[var(--muted)] mt-0.5">
            Your jobs in this browser and the status of the download tools.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <StatusBadge tone={tools ? (tools.ytDlpReady ? 'success' : 'error') : 'neutral'} dot>
            {tools ? (tools.ytDlpReady ? `yt-dlp ${tools.ytDlpVersion}` : 'yt-dlp missing') : 'yt-dlp --'}
          </StatusBadge>
          <StatusBadge tone={tools ? (tools.ffmpegReady ? 'cyan' : 'error') : 'neutral'} dot>
            {tools ? (tools.ffmpegReady ? `ffmpeg ${tools.ffmpegVersion}` : 'ffmpeg missing') : 'ffmpeg --'}
          </StatusBadge>
          <StatusBadge tone={tools ? (tools.denoReady ? 'cyan' : 'error') : 'neutral'} dot>
            {tools ? (tools.denoReady ? `Deno ${tools.denoVersion}` : 'Deno missing') : 'Deno --'}
          </StatusBadge>
        </div>
      </div>

      {/* Stat Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        {stats.map((s) => {
          const Icon = s.icon;
          return (
            <div key={s.label} className="tn-card p-4 flex items-start justify-between gap-3">
              <div>
                <span className="text-xs font-medium text-[var(--muted)]">{s.label}</span>
                <div className="text-2xl font-bold font-mono mt-1">{s.value}</div>
                <span className="text-[11px] text-[var(--muted)] mt-1 inline-block">{s.sub}</span>
              </div>
              <div
                className={`w-9 h-9 rounded-lg bg-[var(--elevated)] border border-[var(--border)] flex items-center justify-center ${s.tone}`}
              >
                <Icon className="w-4 h-4" />
              </div>
            </div>
          );
        })}
      </div>

      {/* Quick Actions */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
        {quickActions.map((qa) => {
          const Icon = qa.icon;
          return (
            <button
              key={qa.label}
              type="button"
              onClick={() => onNavigate(qa.route)}
              className="tn-card p-4 text-left hover:border-[var(--accent)]/50 transition-all group cursor-pointer tn-focus"
            >
              <div className="flex items-center justify-between">
                <Icon className={`w-4 h-4 ${qa.accent}`} />
                <ArrowUpRight className="w-4 h-4 text-[var(--muted)] group-hover:text-[var(--accent)] transition-colors" />
              </div>
              <div className="text-sm font-semibold mt-3">{qa.label}</div>
              <div className="text-xs text-[var(--muted)] mt-0.5">{qa.desc}</div>
            </button>
          );
        })}
      </div>

      {/* Active Jobs + Ready to download */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        {/* Active Jobs */}
        <div className="lg:col-span-7 tn-card p-5 space-y-4">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <ListOrdered className="w-4 h-4 text-[var(--accent)]" />
              <h2 className="text-base font-semibold">Active Queue</h2>
              <StatusBadge tone="cyan">{activeJobs.length} active</StatusBadge>
            </div>
            <Button variant="ghost" size="sm" onClick={() => onNavigate('queue')}>
              View all
            </Button>
          </div>

          {activeJobs.length === 0 ? (
            <div className="p-6 text-center rounded-xl bg-[var(--bg)] border border-[var(--border)]">
              <CheckCircle2 className="w-6 h-6 text-[var(--success)] mx-auto mb-2" />
              <p className="text-sm font-medium">Nothing is running</p>
              <p className="text-xs text-[var(--muted)] mt-0.5">
                Paste a YouTube link above to start a new download.
              </p>
            </div>
          ) : (
            <div className="space-y-3">
              {activeJobs.slice(0, 4).map((job) => (
                <div
                  key={job.id}
                  className="p-3.5 rounded-xl bg-[var(--bg)] border border-[var(--border)] space-y-2.5"
                >
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0">
                      <div className="text-sm font-medium truncate">{job.title}</div>
                      <div className="text-xs font-mono text-[var(--muted)] mt-0.5">
                        {[job.formatLabel, job.speed, job.eta && `ETA ${job.eta}`].filter(Boolean).join(' · ')}
                      </div>
                    </div>
                    <StatusBadge
                      tone={
                        job.state === 'running'
                          ? 'cyan'
                          : job.state === 'paused'
                            ? 'warning'
                            : 'neutral'
                      }
                      dot
                    >
                      {job.state}
                    </StatusBadge>
                  </div>
                  <div className="flex items-center gap-3">
                    <ProgressBar
                      label={`Progress of ${job.title}`}
                      value={job.progress}
                      tone={job.state === 'paused' ? 'warning' : 'cyan'}
                      height="sm"
                    />
                    <span className="text-xs font-mono text-[var(--muted)] w-10 text-right">
                      {job.progress}%
                    </span>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>

        {/* Finished jobs whose files can still be downloaded */}
        <div className="lg:col-span-5 tn-card p-5 space-y-4">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <FolderOpen className="w-4 h-4 text-[var(--secondary)]" />
              <h2 className="text-base font-semibold">Ready to download</h2>
            </div>
            <Button variant="ghost" size="sm" onClick={() => onNavigate('queue')}>
              Open Queue
            </Button>
          </div>
          {readyJobs.length === 0 ? (
            <p className="text-xs text-[var(--muted)]">
              Finished jobs appear here with their files for 24 hours.
            </p>
          ) : (
            <div className="space-y-2.5">
              {readyJobs.slice(0, 4).map((job) => (
                <button
                  key={job.id}
                  type="button"
                  onClick={() => onNavigate('queue')}
                  className="w-full flex items-center gap-3 p-2.5 rounded-xl bg-[var(--bg)] border border-[var(--border)] hover:border-[var(--accent)]/40 transition-colors text-left cursor-pointer"
                >
                  {job.thumbnail ? (
                    <img
                      src={job.thumbnail}
                      alt=""
                      className="w-16 h-10 rounded-md object-cover shrink-0 border border-[var(--border)]"
                    />
                  ) : null}
                  <div className="min-w-0 flex-1">
                    <div className="text-xs sm:text-sm font-medium truncate">{job.title}</div>
                    <div className="flex items-center gap-2 mt-1">
                      <span className="text-[11px] font-mono text-[var(--muted)]">{job.formatLabel}</span>
                      <span className="text-[11px] font-mono text-[var(--accent)]">{job.createdAt}</span>
                    </div>
                  </div>
                </button>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
