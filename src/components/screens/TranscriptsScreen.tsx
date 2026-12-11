import React, { useEffect, useMemo, useState } from 'react';
import {
  CheckSquare,
  ChevronDown,
  ChevronUp,
  FileText,
  Link2,
  ListVideo,
  Plus,
  Square,
} from 'lucide-react';
import { ApiError, inspect } from '../../lib/api';
import { buildTranscriptPayload, isLanguageCode } from '../../lib/transcriptOptions';
import { CreateJobPayload, InspectResult } from '../../types/nextube';
import { Banner, Button, Chip, SkeletonCard, StatusBadge, Toggle } from '../ui/Primitives';

interface TranscriptsScreenProps {
  url: string;
  onUrlChange: (url: string) => void;
  onAddToQueue: (payload: CreateJobPayload) => Promise<void>;
}

type InspectState =
  | { status: 'idle' }
  | { status: 'loading' }
  | { status: 'ready'; result: InspectResult }
  | { status: 'error'; message: string };

const INSPECT_DELAY_MS = 500;
const FORMATS = ['TXT', 'MD', 'JSON', 'SRT', 'VTT'] as const;
const PRESET_LANGUAGES = ['en', 'en-US', 'es', 'fr', 'de', 'pt', 'ja', 'hi', 'ar'];

export const TranscriptsScreen: React.FC<TranscriptsScreenProps> = ({ url, onUrlChange, onAddToQueue }) => {
  const [inspectState, setInspectState] = useState<InspectState>({ status: 'idle' });
  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [submitting, setSubmitting] = useState(false);

  // Languages in priority order: the first one ticked is tried first.
  const [languages, setLanguages] = useState<string[]>(['en', 'en-US']);
  const [extraLanguages, setExtraLanguages] = useState<string[]>([]);
  const [customLanguage, setCustomLanguage] = useState('');
  const [anyLanguage, setAnyLanguage] = useState(false);
  const [formats, setFormats] = useState<string[]>(['MD']);
  const [timestamps, setTimestamps] = useState(true);
  const [combine, setCombine] = useState(true);
  const [advancedOpen, setAdvancedOpen] = useState(false);
  const [delayMs, setDelayMs] = useState('350');
  const [retries, setRetries] = useState('3');

  useEffect(() => {
    const trimmed = url.trim();
    if (!trimmed) {
      setInspectState({ status: 'idle' });
      return;
    }
    const controller = new AbortController();
    setInspectState({ status: 'loading' });
    const timer = setTimeout(() => {
      inspect(trimmed, {}, controller.signal)
        .then((result) => {
          setInspectState({ status: 'ready', result });
          setSelectedIds(result.items.map((v) => v.id));
        })
        .catch((error: unknown) => {
          if (controller.signal.aborted) return;
          setInspectState({
            status: 'error',
            message:
              error instanceof ApiError || error instanceof Error ? error.message : 'Could not read this link.',
          });
        });
    }, INSPECT_DELAY_MS);
    return () => {
      clearTimeout(timer);
      controller.abort();
    };
  }, [url]);

  const result = inspectState.status === 'ready' ? inspectState.result : null;
  const items = result?.items ?? [];
  const selected = useMemo(() => items.filter((v) => selectedIds.includes(v.id)), [items, selectedIds]);
  const allSelected = items.length > 0 && selected.length === items.length;
  const languageChoices = [...PRESET_LANGUAGES, ...extraLanguages.filter((l) => !PRESET_LANGUAGES.includes(l))];

  const canSubmit =
    result !== null && selected.length > 0 && formats.length > 0 && (anyLanguage || languages.length > 0) && !submitting;

  const toggleVideo = (id: string) =>
    setSelectedIds((prev) => (prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]));
  const toggleAll = () => setSelectedIds(allSelected ? [] : items.map((v) => v.id));
  const toggleLanguage = (code: string) =>
    setLanguages((prev) => (prev.includes(code) ? prev.filter((l) => l !== code) : [...prev, code]));
  const toggleFormat = (format: string) =>
    setFormats((prev) =>
      prev.includes(format) ? (prev.length > 1 ? prev.filter((f) => f !== format) : prev) : [...prev, format],
    );

  const addCustomLanguage = () => {
    const code = customLanguage.trim();
    if (!isLanguageCode(code)) return;
    setExtraLanguages((prev) => (prev.includes(code) ? prev : [...prev, code]));
    setLanguages((prev) => (prev.includes(code) ? prev : [...prev, code]));
    setCustomLanguage('');
  };

  const handleSubmit = async () => {
    if (!result || !canSubmit) return;
    setSubmitting(true);
    try {
      await onAddToQueue(
        buildTranscriptPayload({
          source: { url: result.url, title: result.title, thumbnail: result.thumbnail },
          videos: selected.map((v) => ({ id: v.id, title: v.title })),
          formats,
          languages,
          anyLanguage,
          timestamps,
          combine,
          delayMs,
          retries,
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
          <h1 className="text-xl sm:text-2xl font-bold tracking-tight">Transcripts &amp; Captions</h1>
          <p className="text-xs sm:text-sm text-[var(--muted)] mt-0.5">
            Fetch the captions of a video, playlist or channel as clean text, Markdown, JSON, SRT or VTT.
          </p>
        </div>
        <Button size="lg" icon={<FileText className="w-4 h-4" />} onClick={handleSubmit} disabled={!canSubmit}>
          Add to queue ({selected.length})
        </Button>
      </div>

      <div className="tn-card p-4 sm:p-5 space-y-4">
        <div className="relative">
          <Link2 className="w-4 h-4 text-[var(--muted)] absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={url}
            onChange={(e) => onUrlChange(e.target.value)}
            placeholder="Paste a YouTube video, playlist, or channel URL..."
            className="tn-input w-full pl-9 pr-28 py-2.5 text-xs sm:text-sm font-mono"
          />
          {result && (
            <span className="absolute right-2.5 top-1/2 -translate-y-1/2">
              <StatusBadge tone="cyan" dot>
                {result.kind.toUpperCase()}
              </StatusBadge>
            </span>
          )}
        </div>
        {inspectState.status === 'idle' && (
          <p className="text-xs text-[var(--muted)]">
            Paste a link to see its videos. Nothing is fetched until you add it to the queue.
          </p>
        )}
        {inspectState.status === 'loading' && <SkeletonCard />}
        {inspectState.status === 'error' && (
          <Banner tone="error" title="Could not read this link" description={inspectState.message} />
        )}
        {result && (
          <div className="flex items-center gap-3 p-3 rounded-xl bg-[var(--bg)] border border-[var(--border)]">
            {result.thumbnail && (
              <img
                src={result.thumbnail}
                alt=""
                className="w-24 h-14 rounded-lg object-cover border border-[var(--border)] shrink-0"
              />
            )}
            <div className="min-w-0">
              <h2 className="text-sm font-semibold truncate">{result.title}</h2>
              <p className="text-xs font-mono text-[var(--muted)]">
                {result.itemCount} {result.itemCount === 1 ? 'video' : 'videos'}
                {result.truncated && ' (first part shown; the list has more)'}
              </p>
            </div>
          </div>
        )}
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* Videos */}
        <div className="lg:col-span-7 tn-card overflow-hidden">
          <div className="p-4 border-b border-[var(--border)] flex items-center justify-between gap-3">
            <div className="flex items-center gap-2">
              <ListVideo className="w-4 h-4 text-[var(--accent)]" />
              <span className="text-sm font-semibold">Videos</span>
              <span className="text-xs font-mono text-[var(--muted)]">
                ({selected.length} of {items.length} ticked)
              </span>
            </div>
            <button
              type="button"
              onClick={toggleAll}
              disabled={items.length === 0}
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
          {items.length === 0 ? (
            <p className="p-6 text-xs text-[var(--muted)]">The videos in the link will be listed here.</p>
          ) : (
            <ul className="max-h-[28rem] overflow-y-auto divide-y divide-[var(--border)]">
              {items.map((video) => {
                const checked = selectedIds.includes(video.id);
                return (
                  <li key={video.id}>
                    <button
                      type="button"
                      onClick={() => toggleVideo(video.id)}
                      className="w-full flex items-center gap-3 px-4 py-2.5 text-left hover:bg-[var(--elevated)]/50 cursor-pointer"
                    >
                      {checked ? (
                        <CheckSquare className="w-4 h-4 text-[var(--accent)] shrink-0" />
                      ) : (
                        <Square className="w-4 h-4 text-[var(--muted)] shrink-0" />
                      )}
                      <span className="w-8 shrink-0 text-xs font-mono text-[var(--muted)]">{video.index}</span>
                      <span className="flex-1 min-w-0 text-xs sm:text-sm truncate">{video.title}</span>
                      {video.hasCaptions === false && <StatusBadge tone="neutral">no captions</StatusBadge>}
                      <span className="shrink-0 text-xs font-mono text-[var(--muted)]">{video.duration}</span>
                    </button>
                  </li>
                );
              })}
            </ul>
          )}
        </div>

        {/* Options */}
        <div className="lg:col-span-5 tn-card p-4 sm:p-5 space-y-5">
          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <span className="text-xs font-medium text-[var(--muted)]">Language priority</span>
              <Toggle label="Any language" checked={anyLanguage} onChange={setAnyLanguage} />
            </div>
            <div className="flex flex-wrap gap-1.5">
              {languageChoices.map((lang) => (
                <Chip key={lang} mono selected={languages.includes(lang)} onClick={() => toggleLanguage(lang)}>
                  {lang}
                </Chip>
              ))}
            </div>
            <div className="flex gap-2">
              <input
                type="text"
                value={customLanguage}
                onChange={(e) => setCustomLanguage(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter') addCustomLanguage();
                }}
                placeholder="Another code, e.g. pt-BR"
                className="tn-input flex-1 px-2.5 py-1.5 text-xs font-mono"
              />
              <Button
                variant="outline"
                size="sm"
                icon={<Plus className="w-3.5 h-3.5" />}
                disabled={!isLanguageCode(customLanguage)}
                onClick={addCustomLanguage}
              >
                Add
              </Button>
            </div>
            <p className="text-[11px] text-[var(--muted)]">
              The first ticked language is tried first. Captions written by a person are preferred over
              automatic ones. "Any language" falls back to the video's own language.
            </p>
          </div>

          <div className="space-y-2">
            <span className="text-xs font-medium text-[var(--muted)] block">Output formats</span>
            <div className="flex flex-wrap gap-1.5">
              {FORMATS.map((format) => (
                <Chip key={format} mono selected={formats.includes(format)} onClick={() => toggleFormat(format)}>
                  {format}
                </Chip>
              ))}
            </div>
          </div>

          <div className="space-y-2.5">
            <Toggle label="Include timestamps (TXT and MD)" checked={timestamps} onChange={setTimestamps} />
            <Toggle label="Also make one combined Markdown file" checked={combine} onChange={setCombine} />
          </div>

          <div className="pt-1 border-t border-[var(--border)]">
            <button
              type="button"
              onClick={() => setAdvancedOpen((v) => !v)}
              className="inline-flex items-center gap-1.5 text-xs font-medium text-[var(--muted)] hover:text-[var(--text)] cursor-pointer mt-3"
            >
              {advancedOpen ? <ChevronUp className="w-3.5 h-3.5" /> : <ChevronDown className="w-3.5 h-3.5" />}
              Advanced (delay and retries)
            </button>
            {advancedOpen && (
              <div className="grid grid-cols-2 gap-3 mt-3">
                <div>
                  <label className="text-[11px] text-[var(--muted)] block mb-1">Delay between videos (ms)</label>
                  <input
                    type="number"
                    min={250}
                    value={delayMs}
                    onChange={(e) => setDelayMs(e.target.value)}
                    className="tn-input w-full px-2.5 py-1.5 text-xs font-mono"
                  />
                </div>
                <div>
                  <label className="text-[11px] text-[var(--muted)] block mb-1">Retries per video</label>
                  <input
                    type="number"
                    min={0}
                    max={5}
                    value={retries}
                    onChange={(e) => setRetries(e.target.value)}
                    className="tn-input w-full px-2.5 py-1.5 text-xs font-mono"
                  />
                </div>
                <p className="col-span-2 text-[11px] text-[var(--muted)]">
                  The server keeps the delay between 250 ms and 10 s and the retries between 0 and 5. If
                  YouTube starts refusing requests the job stops asking and skips the rest.
                </p>
              </div>
            )}
          </div>

          <p className="text-[11px] text-[var(--muted)] border-t border-[var(--border)] pt-3">
            The job appears in the Queue. When it finishes, its files hold one transcript per video, the
            combined file, and <span className="font-mono">index.csv</span> with what happened to each
            video.
          </p>
        </div>
      </div>
    </div>
  );
};
