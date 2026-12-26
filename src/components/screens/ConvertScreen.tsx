import React, { useEffect, useMemo, useRef, useState } from 'react';
import { CheckSquare, FileAudio, FolderOpen, RefreshCw, Square, Upload, X } from 'lucide-react';
import { ApiError, listJobFiles, uploadFile } from '../../lib/api';
import {
  AUDIO_KBPS,
  audioMegabytesPerMinute,
  buildConvertPayload,
  CONVERT_FORMATS,
  isAudioFormat,
  isMediaFile,
  MEDIA_ACCEPT,
  VIDEO_QUALITIES,
} from '../../lib/convertOptions';
import { countLabel, formatBytes } from '../../lib/format';
import { JobFileDto, mapJob } from '../../lib/jobs';
import { useSystemStatus } from '../../lib/useSystemStatus';
import { CreateJobPayload, QueueJob } from '../../types/nextube';
import { Banner, Button, Chip, ChoiceGroup, LiveStatus, ProgressBar, SkeletonCard } from '../ui/Primitives';

interface ConvertScreenProps {
  jobs: QueueJob[];
  onAddToQueue: (payload: CreateJobPayload) => Promise<void>;
  /** A file from this computer has arrived on the server, as a finished job. */
  onUploaded: (job: QueueJob) => void;
}

type FilesState =
  | { status: 'idle' }
  | { status: 'loading' }
  | { status: 'ready'; files: JobFileDto[] }
  | { status: 'error'; message: string };

export const ConvertScreen: React.FC<ConvertScreenProps> = ({ jobs, onAddToQueue, onUploaded }) => {
  // Only finished jobs have files that are complete and safe to read.
  const finished = useMemo(() => jobs.filter((j) => j.state === 'completed'), [jobs]);
  const [sourceId, setSourceId] = useState<string | null>(null);
  const [filesState, setFilesState] = useState<FilesState>({ status: 'idle' });
  const [selected, setSelected] = useState<string[]>([]);
  const [format, setFormat] = useState('mp3');
  const [audioKbps, setAudioKbps] = useState<number>(192);
  const [videoQuality, setVideoQuality] = useState('balanced');
  const [submitting, setSubmitting] = useState(false);

  const system = useSystemStatus();
  const maxUploadBytes = system.phase === 'ready' ? system.status.maxUploadBytes : 0;
  const fileInput = useRef<HTMLInputElement>(null);
  const [upload, setUpload] = useState<{ name: string; percent: number; controller: AbortController } | null>(null);
  const [uploadError, setUploadError] = useState<string | null>(null);

  const handleUpload = async (file: File | undefined) => {
    if (!file) return;
    setUploadError(null);
    if (!isMediaFile(file.name)) {
      setUploadError('Only audio and video files can be converted.');
      return;
    }
    if (maxUploadBytes > 0 && file.size > maxUploadBytes) {
      setUploadError(`This file is too large (${formatBytes(file.size)}). The limit is ${formatBytes(maxUploadBytes)}.`);
      return;
    }
    const controller = new AbortController();
    setUpload({ name: file.name, percent: 0, controller });
    try {
      const job = mapJob(
        await uploadFile(file, (percent) => setUpload({ name: file.name, percent, controller }), controller.signal),
      );
      onUploaded(job);
      setSourceId(job.id);
    } catch (error) {
      if (!controller.signal.aborted) setUploadError(error instanceof Error ? error.message : 'Please try again.');
    } finally {
      setUpload(null);
    }
  };

  const source = finished.find((j) => j.id === sourceId) ?? null;

  useEffect(() => {
    if (!sourceId) {
      setFilesState({ status: 'idle' });
      return;
    }
    let cancelled = false;
    setFilesState({ status: 'loading' });
    setSelected([]);
    listJobFiles(sourceId)
      .then((dto) => {
        if (cancelled) return;
        const media = dto.files.filter((f) => isMediaFile(f.name));
        setFilesState({ status: 'ready', files: media });
        setSelected(media.map((f) => f.path));
      })
      .catch((error: unknown) => {
        if (cancelled) return;
        setFilesState({
          status: 'error',
          message: error instanceof ApiError || error instanceof Error ? error.message : 'Could not list the files.',
        });
      });
    return () => {
      cancelled = true;
    };
  }, [sourceId]);

  const files = filesState.status === 'ready' ? filesState.files : [];
  const audioTarget = isAudioFormat(format);
  const canSubmit = source !== null && selected.length > 0 && !submitting;

  const toggleFile = (path: string) =>
    setSelected((prev) => (prev.includes(path) ? prev.filter((p) => p !== path) : [...prev, path]));
  const allSelected = files.length > 0 && selected.length === files.length;

  const handleSubmit = async () => {
    if (!source || !canSubmit) return;
    setSubmitting(true);
    try {
      await onAddToQueue(
        buildConvertPayload({
          sourceJob: { id: source.id, url: source.sourceUrl, title: source.title },
          files: selected,
          format,
          audioKbps,
          videoQuality,
        }),
      );
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl sm:text-2xl font-bold tracking-tight">Convert</h1>
          <p className="text-xs sm:text-sm text-[var(--muted)] mt-0.5">
            Turn the files of a finished job, or a file from your computer, into MP3, M4A, MP4 or WebM.
          </p>
        </div>
        <Button size="lg" icon={<RefreshCw className="w-4 h-4" />} onClick={handleSubmit} disabled={!canSubmit}>
          Add to queue ({selected.length})
        </Button>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        <div className="lg:col-span-7 space-y-6">
          {/* 1. Which finished job */}
          <div className="tn-card overflow-hidden">
            <div className="p-4 border-b border-[var(--border)] flex flex-wrap items-center justify-between gap-3">
              <div className="flex items-center gap-2">
                <FolderOpen className="w-4 h-4 text-[var(--accent)]" />
                <h2 className="text-sm font-semibold">1. Choose a finished job or your own file</h2>
              </div>
              <input
                ref={fileInput}
                type="file"
                accept={MEDIA_ACCEPT}
                aria-label="File to convert"
                className="hidden"
                onChange={(e) => {
                  const file = e.target.files?.[0];
                  e.target.value = ''; // so choosing the same file again still triggers
                  void handleUpload(file);
                }}
              />
              <Button
                variant="outline"
                size="sm"
                icon={upload ? <X className="w-3.5 h-3.5" /> : <Upload className="w-3.5 h-3.5" />}
                onClick={() => (upload ? upload.controller.abort() : fileInput.current?.click())}
              >
                {upload ? 'Cancel upload' : 'Upload a file'}
              </Button>
            </div>
            <LiveStatus>{upload ? `Uploading ${upload.name}` : ''}</LiveStatus>
            {upload && (
              <div className="p-4 border-b border-[var(--border)] space-y-2">
                <div className="flex items-center justify-between gap-3 text-xs">
                  <span className="min-w-0 truncate">{upload.name}</span>
                  <span className="shrink-0 font-mono text-[var(--muted)]">
                    {upload.percent < 100 ? `${Math.round(upload.percent)}%` : 'Saving…'}
                  </span>
                </div>
                <ProgressBar value={upload.percent} label={`Uploading ${upload.name}`} height="sm" />
              </div>
            )}
            {uploadError && (
              <div className="p-4 border-b border-[var(--border)]">
                <Banner tone="error" title="Could not upload the file" description={uploadError} />
              </div>
            )}
            {finished.length === 0 ? (
              <p className="p-6 text-xs text-[var(--muted)]">
                Nothing to convert yet. Upload a file, or download something first; its files appear here when the
                job has finished and stay for 24 hours.
              </p>
            ) : (
              <ul className="max-h-64 overflow-y-auto divide-y divide-[var(--border)]">
                {finished.map((job) => (
                  <li key={job.id}>
                    <button
                      type="button"
                      aria-pressed={job.id === sourceId}
                      onClick={() => setSourceId(job.id)}
                      className={`tn-focus-inset w-full flex items-center gap-3 px-4 py-2.5 text-left cursor-pointer hover:bg-[var(--elevated)]/50 ${
                        job.id === sourceId ? 'bg-[var(--elevated)]' : ''
                      }`}
                    >
                      <span
                        className={`w-3.5 h-3.5 rounded-full border shrink-0 ${
                          job.id === sourceId
                            ? 'bg-[var(--accent)] border-[var(--accent)]'
                            : 'border-[var(--muted)]'
                        }`}
                      />
                      <span className="flex-1 min-w-0 text-xs sm:text-sm truncate">{job.title}</span>
                      <span className="shrink-0 text-xs font-mono text-[var(--muted)]">{job.formatLabel}</span>
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </div>

          {/* 2. Which files */}
          <div className="tn-card overflow-hidden">
            <div className="p-4 border-b border-[var(--border)] flex items-center justify-between gap-3">
              <div className="flex items-center gap-2">
                <FileAudio className="w-4 h-4 text-[var(--accent)]" />
                <h2 className="text-sm font-semibold">2. Choose files</h2>
                <span className="text-xs font-mono text-[var(--muted)]">
                  ({selected.length} of {files.length} ticked)
                </span>
              </div>
              <button
                type="button"
                disabled={files.length === 0}
                onClick={() => setSelected(allSelected ? [] : files.map((f) => f.path))}
                className="inline-flex items-center gap-1.5 text-xs text-[var(--muted)] hover:text-[var(--accent)] cursor-pointer disabled:opacity-45 disabled:cursor-not-allowed"
              >
                {allSelected ? (
                  <CheckSquare className="w-4 h-4 text-[var(--accent)]" />
                ) : (
                  <Square className="w-4 h-4" />
                )}
                {allSelected ? 'Untick all' : 'Tick all'}
              </button>
            </div>
            <LiveStatus>
              {filesState.status === 'loading'
                ? 'Loading the files…'
                : filesState.status === 'ready'
                  ? countLabel(files.length, 'file', 'files')
                  : ''}
            </LiveStatus>
            {filesState.status === 'idle' && (
              <p className="p-6 text-xs text-[var(--muted)]">Choose a job above to see its audio and video files.</p>
            )}
            {filesState.status === 'loading' && (
              <div className="p-4">
                <SkeletonCard />
              </div>
            )}
            {filesState.status === 'error' && (
              <div className="p-4">
                <Banner tone="error" title="Could not list the files" description={filesState.message} />
              </div>
            )}
            {filesState.status === 'ready' && files.length === 0 && (
              <p className="p-6 text-xs text-[var(--muted)]">
                This job has no audio or video files (transcripts and code jobs only make text).
              </p>
            )}
            {files.length > 0 && (
              <ul className="max-h-80 overflow-y-auto divide-y divide-[var(--border)]">
                {files.map((file) => {
                  const checked = selected.includes(file.path);
                  return (
                    <li key={file.path}>
                      <button
                        type="button"
                        role="checkbox"
                        aria-checked={checked}
                        onClick={() => toggleFile(file.path)}
                        className="tn-focus-inset w-full flex items-center gap-3 px-4 py-2.5 text-left hover:bg-[var(--elevated)]/50 cursor-pointer"
                      >
                        {checked ? (
                          <CheckSquare className="w-4 h-4 text-[var(--accent)] shrink-0" />
                        ) : (
                          <Square className="w-4 h-4 text-[var(--muted)] shrink-0" />
                        )}
                        <span className="flex-1 min-w-0 text-xs sm:text-sm truncate">{file.path}</span>
                        <span className="shrink-0 text-xs font-mono text-[var(--muted)]">
                          {formatBytes(file.size)}
                        </span>
                      </button>
                    </li>
                  );
                })}
              </ul>
            )}
          </div>
        </div>

        {/* 3. Target */}
        <div className="lg:col-span-5 tn-card p-4 sm:p-5 space-y-5">
          <div className="space-y-2">
            <h2 className="text-xs font-medium text-[var(--muted)] block">3. Convert to</h2>
            <ChoiceGroup label="Convert to">
              {CONVERT_FORMATS.map((f) => (
                <Chip key={f.value} mono selected={format === f.value} onClick={() => setFormat(f.value)}>
                  {f.label}
                </Chip>
              ))}
            </ChoiceGroup>
          </div>

          <div className="space-y-2">
            <span className="text-xs font-medium text-[var(--muted)] block">
              {audioTarget ? 'Audio bitrate' : 'Video quality'}
            </span>
            {audioTarget ? (
              <>
                <ChoiceGroup label="Audio bitrate">
                  {AUDIO_KBPS.map((kbps) => (
                    <Chip key={kbps} mono selected={audioKbps === kbps} onClick={() => setAudioKbps(kbps)}>
                      {kbps} kbps
                    </Chip>
                  ))}
                </ChoiceGroup>
                <p className="text-[11px] text-[var(--muted)]">
                  About {audioMegabytesPerMinute(audioKbps)} MB per minute of sound.
                </p>
              </>
            ) : (
              <>
                <ChoiceGroup label="Video quality">
                  {VIDEO_QUALITIES.map((q) => (
                    <Chip key={q.value} selected={videoQuality === q.value} onClick={() => setVideoQuality(q.value)}>
                      {q.label}
                    </Chip>
                  ))}
                </ChoiceGroup>
                <p className="text-[11px] text-[var(--muted)]">
                  Sound uses the bitrate below. High keeps the most detail and makes the biggest file.
                </p>
                <ChoiceGroup label="Audio bitrate">
                  {AUDIO_KBPS.map((kbps) => (
                    <Chip key={kbps} mono selected={audioKbps === kbps} onClick={() => setAudioKbps(kbps)}>
                      {kbps}k
                    </Chip>
                  ))}
                </ChoiceGroup>
              </>
            )}
          </div>

          {format === 'webm' && (
            <Banner
              tone="warning"
              title="WebM takes a while"
              description="Encoding VP9 is slow. A long video can take several times its own length on a shared server. Prefer MP4 unless you need WebM."
            />
          )}

          <p className="text-[11px] text-[var(--muted)] border-t border-[var(--border)] pt-3">
            The job appears in the Queue; its converted files are kept for 24 hours like any other job. The
            original files are not changed. A video with no sound cannot become an MP3 or M4A.
          </p>
        </div>
      </div>
    </div>
  );
};
