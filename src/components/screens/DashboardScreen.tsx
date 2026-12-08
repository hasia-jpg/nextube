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
import { LibraryItem, NavRoute, QueueJob } from '../../types/nextube';
import { Button, ProgressBar, StatusBadge } from '../ui/Primitives';
import { useSystemStatus } from '../../lib/useSystemStatus';

interface DashboardScreenProps {
  jobs: QueueJob[];
  libraryItems: LibraryItem[];
  onNavigate: (route: NavRoute) => void;
}

export const DashboardScreen: React.FC<DashboardScreenProps> = ({
  jobs,
  libraryItems,
  onNavigate,
}) => {
  const system = useSystemStatus();
  const tools = system.phase === 'ready' ? system.status : null;
  const activeJobs = jobs.filter(
    (j) => j.state === 'running' || j.state === 'queued' || j.state === 'paused'
  );

  const stats = [
    {
      label: 'Downloads',
      value: '128',
      sub: '+12 this week',
      icon: Download,
      tone: 'text-[var(--accent)]',
    },
    {
      label: 'Transcripts',
      value: '64',
      sub: 'MD, VTT, JSON',
      icon: FileText,
      tone: 'text-[var(--success)]',
    },
    {
      label: 'Code Files',
      value: '42',
      sub: 'Java, Py, TS, C++',
      icon: Code2,
      tone: 'text-[var(--secondary)]',
    },
    {
      label: 'Storage Used',
      value: '14.2 GB',
      sub: 'of 50 GB storage',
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
            Overview of your study library, active jobs, and service status.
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

      {/* Active Jobs + Recent Library */}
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
              <p className="text-sm font-medium">All jobs completed</p>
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
                        {job.formatLabel} · {job.speed} · ETA {job.eta}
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

        {/* Recent Library Items */}
        <div className="lg:col-span-5 tn-card p-5 space-y-4">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <FolderOpen className="w-4 h-4 text-[var(--secondary)]" />
              <h2 className="text-base font-semibold">Recent Library</h2>
            </div>
            <Button variant="ghost" size="sm" onClick={() => onNavigate('library')}>
              Open Library
            </Button>
          </div>
          <div className="space-y-2.5">
            {libraryItems.slice(0, 4).map((item) => (
              <button
                key={item.id}
                type="button"
                onClick={() => onNavigate('library')}
                className="w-full flex items-center gap-3 p-2.5 rounded-xl bg-[var(--bg)] border border-[var(--border)] hover:border-[var(--accent)]/40 transition-colors text-left cursor-pointer"
              >
                <img
                  src={item.thumbnail}
                  alt={item.title}
                  className="w-16 h-10 rounded-md object-cover shrink-0 border border-[var(--border)]"
                />
                <div className="min-w-0 flex-1">
                  <div className="text-xs sm:text-sm font-medium truncate">{item.title}</div>
                  <div className="flex items-center gap-2 mt-1">
                    <span className="text-[11px] font-mono text-[var(--muted)]">{item.folder}</span>
                    <span className="text-[11px] font-mono text-[var(--accent)]">{item.size}</span>
                  </div>
                </div>
              </button>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
};
