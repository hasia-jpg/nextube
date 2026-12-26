import React, { useState } from 'react';
import { ChevronDown, ChevronUp, FileText, Link2, Plus } from 'lucide-react';
import { inspectStatusText } from '../../lib/format';
import { buildTranscriptPayload, isLanguageCode } from '../../lib/transcriptOptions';
import { useInspectResult } from '../../lib/useInspectResult';
import { CreateJobPayload } from '../../types/nextube';
import { TranscriptSearch } from '../shared/TranscriptSearch';
import { VideoPicker } from '../shared/VideoPicker';
import {
  Banner,
  Button,
  Chip,
  ChoiceGroup,
  LiveStatus,
  SegmentedControl,
  SkeletonCard,
  StatusBadge,
  Toggle,
} from '../ui/Primitives';
import { getDefaultTranscriptFormats, getPreferredLanguages } from '../../lib/preferences';

interface TranscriptsScreenProps {
  url: string;
  onUrlChange: (url: string) => void;
  onAddToQueue: (payload: CreateJobPayload) => Promise<void>;
}

const FORMATS = ['TXT', 'MD', 'JSON', 'SRT', 'VTT'] as const;
const PRESET_LANGUAGES = ['en', 'en-US', 'es', 'fr', 'de', 'pt', 'ja', 'hi', 'ar'];

export const TranscriptsScreen: React.FC<TranscriptsScreenProps> = ({ url, onUrlChange, onAddToQueue }) => {
  const { state: inspectState, selectedIds, setSelectedIds } = useInspectResult(url);
  const [submitting, setSubmitting] = useState(false);
  const [view, setView] = useState<'get' | 'search'>('get');

  // Languages in priority order: the first one ticked is tried first.
  const [languages, setLanguages] = useState<string[]>(() => getPreferredLanguages());
  const [extraLanguages, setExtraLanguages] = useState<string[]>([]);
  const [customLanguage, setCustomLanguage] = useState('');
  const [anyLanguage, setAnyLanguage] = useState(false);
  const [formats, setFormats] = useState<string[]>(() => getDefaultTranscriptFormats());
  const [timestamps, setTimestamps] = useState(true);
  const [combine, setCombine] = useState(true);
  const [advancedOpen, setAdvancedOpen] = useState(false);
  const [delayMs, setDelayMs] = useState('350');
  const [retries, setRetries] = useState('3');

  const result = inspectState.status === 'ready' ? inspectState.result : null;
  const items = result?.items ?? [];
  const selected = items.filter((v) => selectedIds.includes(v.id));
  const languageChoices = [...PRESET_LANGUAGES, ...extraLanguages.filter((l) => !PRESET_LANGUAGES.includes(l))];

  const canSubmit =
    result !== null && selected.length > 0 && formats.length > 0 && (anyLanguage || languages.length > 0) && !submitting;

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
        {view === 'get' && (
          <Button size="lg" icon={<FileText className="w-4 h-4" />} onClick={handleSubmit} disabled={!canSubmit}>
            Add to queue ({selected.length})
          </Button>
        )}
      </div>

      <SegmentedControl
        label="Get or search transcripts"
        value={view}
        onChange={setView}
        options={[
          { label: 'Get transcripts', value: 'get' },
          { label: 'Search yours', value: 'search' },
        ]}
      />

      {view === 'search' ? (
        <TranscriptSearch />
      ) : (
        <>

          <div className="tn-card p-4 sm:p-5 space-y-4">
            <div className="relative">
              <Link2 className="w-4 h-4 text-[var(--muted)] absolute left-3 top-1/2 -translate-y-1/2" />
              <input
                type="text"
                aria-label="YouTube link"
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
            <LiveStatus>{inspectStatusText(inspectState)}</LiveStatus>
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
            <div className="lg:col-span-7">
              <VideoPicker items={items} selectedIds={selectedIds} onChange={setSelectedIds} />
            </div>

            {/* Options */}
            <div className="lg:col-span-5 tn-card p-4 sm:p-5 space-y-5">
              <div className="space-y-2">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-medium text-[var(--muted)]">Language priority</span>
                  <Toggle label="Any language" checked={anyLanguage} onChange={setAnyLanguage} />
                </div>
                <ChoiceGroup label="Languages">
                  {languageChoices.map((lang) => (
                    <Chip key={lang} mono selected={languages.includes(lang)} onClick={() => toggleLanguage(lang)}>
                      {lang}
                    </Chip>
                  ))}
                </ChoiceGroup>
                <div className="flex gap-2">
                  <input
                    type="text"
                    aria-label="Another language code"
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
                <ChoiceGroup label="Output formats">
                  {FORMATS.map((format) => (
                    <Chip key={format} mono selected={formats.includes(format)} onClick={() => toggleFormat(format)}>
                      {format}
                    </Chip>
                  ))}
                </ChoiceGroup>
              </div>

              <div className="space-y-2.5">
                <Toggle label="Include timestamps (TXT and MD)" checked={timestamps} onChange={setTimestamps} />
                <Toggle label="Also make one combined Markdown file" checked={combine} onChange={setCombine} />
              </div>

              <div className="pt-1 border-t border-[var(--border)]">
                <button
                  type="button"
                  aria-expanded={advancedOpen}
                  onClick={() => setAdvancedOpen((v) => !v)}
                  className="inline-flex items-center gap-1.5 text-xs font-medium text-[var(--muted)] hover:text-[var(--text)] cursor-pointer mt-3"
                >
                  {advancedOpen ? <ChevronUp className="w-3.5 h-3.5" /> : <ChevronDown className="w-3.5 h-3.5" />}
                  Advanced (delay and retries)
                </button>
                {advancedOpen && (
                  <div className="grid grid-cols-2 gap-3 mt-3">
                    <label className="block">
                      <span className="text-[11px] text-[var(--muted)] block mb-1">Delay between videos (ms)</span>
                      <input
                        type="number"
                        min={250}
                        value={delayMs}
                        onChange={(e) => setDelayMs(e.target.value)}
                        className="tn-input w-full px-2.5 py-1.5 text-xs font-mono"
                      />
                    </label>
                    <label className="block">
                      <span className="text-[11px] text-[var(--muted)] block mb-1">Retries per video</span>
                      <input
                        type="number"
                        min={0}
                        max={5}
                        value={retries}
                        onChange={(e) => setRetries(e.target.value)}
                        className="tn-input w-full px-2.5 py-1.5 text-xs font-mono"
                      />
                    </label>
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
        </>
      )}
    </div>
  );
};
