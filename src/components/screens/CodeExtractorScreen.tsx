import React, { useState } from 'react';
import { ChevronDown, ChevronUp, Code2, Link2 } from 'lucide-react';
import { buildCodePayload, CODE_LANGUAGES, MAX_SCREEN_VIDEOS } from '../../lib/codeOptions';
import { inspectStatusText } from '../../lib/format';
import { useInspectResult } from '../../lib/useInspectResult';
import { useSystemStatus } from '../../lib/useSystemStatus';
import { CreateJobPayload } from '../../types/nextube';
import { VideoPicker } from '../shared/VideoPicker';
import { Banner, Button, Chip, ChoiceGroup, LiveStatus, SkeletonCard, StatusBadge, Toggle } from '../ui/Primitives';

interface CodeExtractorScreenProps {
  url: string;
  onUrlChange: (url: string) => void;
  onAddToQueue: (payload: CreateJobPayload) => Promise<void>;
}

export const CodeExtractorScreen: React.FC<CodeExtractorScreenProps> = ({ url, onUrlChange, onAddToQueue }) => {
  const { state, selectedIds, setSelectedIds } = useInspectResult(url);
  const [submitting, setSubmitting] = useState(false);

  const [language, setLanguage] = useState('auto');
  const [wrapInClass, setWrapInClass] = useState(true);
  const [searchComments, setSearchComments] = useState(true);
  const [downloadRepos, setDownloadRepos] = useState(false);
  const [readScreen, setReadScreen] = useState(false);
  const system = useSystemStatus();
  const [advancedOpen, setAdvancedOpen] = useState(false);
  const [minLines, setMinLines] = useState('2');
  const [delayMs, setDelayMs] = useState('350');
  const [retries, setRetries] = useState('3');

  const result = state.status === 'ready' ? state.result : null;
  const items = result?.items ?? [];
  const selected = items.filter((v) => selectedIds.includes(v.id));
  const tooManyToRead = readScreen && selected.length > MAX_SCREEN_VIDEOS;
  const canSubmit = result !== null && selected.length > 0 && !tooManyToRead && !submitting;

  const handleSubmit = async () => {
    if (!result || !canSubmit) return;
    setSubmitting(true);
    try {
      await onAddToQueue(
        buildCodePayload({
          source: { url: result.url, title: result.title, thumbnail: result.thumbnail },
          videos: selected.map((v) => ({ id: v.id, title: v.title })),
          language,
          wrapInClass,
          searchComments,
          downloadRepos,
          readScreen,
          minLines,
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
          <h1 className="text-xl sm:text-2xl font-bold tracking-tight">Code Extractor</h1>
          <p className="text-xs sm:text-sm text-[var(--muted)] mt-0.5">
            Collect the code and GitHub links that the author shared in each video's description or comments.
          </p>
        </div>
        <Button size="lg" icon={<Code2 className="w-4 h-4" />} onClick={handleSubmit} disabled={!canSubmit}>
          Add to queue ({selected.length})
        </Button>
      </div>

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
        <LiveStatus>{inspectStatusText(state)}</LiveStatus>
        {state.status === 'idle' && (
          <p className="text-xs text-[var(--muted)]">
            Paste a link to see its videos. Nothing is fetched until you add it to the queue.
          </p>
        )}
        {state.status === 'loading' && <SkeletonCard />}
        {state.status === 'error' && (
          <Banner tone="error" title="Could not read this link" description={state.message} />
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

        <div className="lg:col-span-5 tn-card p-4 sm:p-5 space-y-5">
          <div className="space-y-2">
            <span className="text-xs font-medium text-[var(--muted)] block">Language</span>
            <ChoiceGroup label="Language">
              {CODE_LANGUAGES.map((l) => (
                <Chip key={l.value} selected={language === l.value} onClick={() => setLanguage(l.value)}>
                  {l.label}
                </Chip>
              ))}
            </ChoiceGroup>
            <p className="text-[11px] text-[var(--muted)]">
              Auto-detect looks at each block of code. Pick a language if the guess is wrong.
            </p>
          </div>

          <div className="space-y-2.5">
            <Toggle
              label="Look in comments too (pinned comment, then the uploader's)"
              checked={searchComments}
              onChange={setSearchComments}
            />
            <Toggle
              label="Wrap Java snippets in a class so they compile"
              checked={wrapInClass}
              onChange={setWrapInClass}
            />
            <Toggle
              label="Download linked GitHub repositories (public, up to 10, 50 MB each)"
              checked={downloadRepos}
              onChange={setDownloadRepos}
            />
            {system.phase === 'ready' && system.status.tesseractReady && (
              <Toggle
                label="Read the picture when the text has no code (Beta)"
                description="Finds code shown on the screen. It is slow, and letters can be misread, so expect mistakes."
                checked={readScreen}
                onChange={setReadScreen}
              />
            )}
            {system.phase === 'ready' && !system.status.tesseractReady && (
              <p className="text-xs text-[var(--muted)]">
                This server cannot read pictures, so code that is only shown on the screen is not found. It needs
                Tesseract.
              </p>
            )}
            {tooManyToRead && (
              <Banner
                tone="error"
                title="Too many videos"
                description={`The picture can be read for at most ${MAX_SCREEN_VIDEOS} videos at a time. Untick some, or turn this off.`}
              />
            )}
          </div>

          <div className="pt-1 border-t border-[var(--border)]">
            <button
              type="button"
              aria-expanded={advancedOpen}
              onClick={() => setAdvancedOpen((v) => !v)}
              className="inline-flex items-center gap-1.5 text-xs font-medium text-[var(--muted)] hover:text-[var(--text)] cursor-pointer mt-3"
            >
              {advancedOpen ? <ChevronUp className="w-3.5 h-3.5" /> : <ChevronDown className="w-3.5 h-3.5" />}
              Advanced
            </button>
            {advancedOpen && (
              <div className="grid grid-cols-3 gap-3 mt-3">
                <label className="block">
                  <span className="text-[11px] text-[var(--muted)] block mb-1">Min. code lines</span>
                  <input
                    type="number"
                    min={1}
                    max={20}
                    value={minLines}
                    onChange={(e) => setMinLines(e.target.value)}
                    className="tn-input w-full px-2.5 py-1.5 text-xs font-mono"
                  />
                </label>
                <label className="block">
                  <span className="text-[11px] text-[var(--muted)] block mb-1">Delay (ms)</span>
                  <input
                    type="number"
                    min={250}
                    value={delayMs}
                    onChange={(e) => setDelayMs(e.target.value)}
                    className="tn-input w-full px-2.5 py-1.5 text-xs font-mono"
                  />
                </label>
                <label className="block">
                  <span className="text-[11px] text-[var(--muted)] block mb-1">Retries</span>
                  <input
                    type="number"
                    min={0}
                    max={5}
                    value={retries}
                    onChange={(e) => setRetries(e.target.value)}
                    className="tn-input w-full px-2.5 py-1.5 text-xs font-mono"
                  />
                </label>
                <p className="col-span-3 text-[11px] text-[var(--muted)]">
                  A block needs at least this many lines of code to count. The server keeps the delay between
                  250 ms and 10 s and the retries between 0 and 5. If YouTube starts refusing requests the job
                  stops asking and skips the rest.
                </p>
              </div>
            )}
          </div>

          <p className="text-[11px] text-[var(--muted)] border-t border-[var(--border)] pt-3">
            The job appears in the Queue. Its files hold one folder per video (like{' '}
            <span className="font-mono">01_Title/Main.java</span>), a <span className="font-mono">description.txt</span>{' '}
            when a video has no code, <span className="font-mono">on_screen_code.txt</span> when it was read from the
            picture, GitHub links, and <span className="font-mono">index.csv</span> with what
            happened to each video.
          </p>
        </div>
      </div>
    </div>
  );
};
