import React, { useEffect, useMemo, useState } from 'react';
import {
  Calendar,
  CheckSquare,
  Download,
  Filter,
  Link2,
  ListVideo,
  Sliders,
  Square,
} from 'lucide-react';
import { detectYoutubeUrlType } from '../../data/mockData';
import { ApiError, inspect } from '../../lib/api';
import { buildDownloadOptions } from '../../lib/downloadOptions';
import { MAX_BATCH_LINKS, parseLinks } from '../../lib/links';
import { BatchSettings } from '../../lib/useWaitingList';
import { CreateJobPayload, InspectResult } from '../../types/nextube';
import {
  AudioChoice,
  getDefaultAudio,
  getDefaultQuality,
  getDefaultSubtitleLanguages,
  VideoQuality,
} from '../../lib/preferences';
import { inspectStatusText } from '../../lib/format';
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

interface DownloadScreenProps {
  url: string;
  onUrlChange: (url: string) => void;
  /** Resolves when the job was created (or the failure was reported to the person). */
  onAddToQueue: (payload: CreateJobPayload) => Promise<void>;
  /** Several links at once, all with the same settings. */
  onAddBatch: (urls: string[], settings: BatchSettings) => void;
}

/** What the screen knows about the pasted link. */
type InspectState =
  | { status: 'idle' }
  | { status: 'loading' }
  | { status: 'ready'; result: InspectResult }
  | { status: 'error'; message: string };

/** Wait this long after the last keystroke before looking the link up. */
const INSPECT_DELAY_MS = 500;

export const DownloadScreen: React.FC<DownloadScreenProps> = ({
  url,
  onUrlChange,
  onAddToQueue,
  onAddBatch,
}) => {
  const activeUrl = url;
  const detected = detectYoutubeUrlType(activeUrl);

  const [inspectState, setInspectState] = useState<InspectState>({ status: 'idle' });
  const [submitting, setSubmitting] = useState(false);
  const [batch, setBatch] = useState(false);
  const [batchText, setBatchText] = useState('');
  const parsed = useMemo(() => parseLinks(batchText), [batchText]);
  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [rangeStart, setRangeStart] = useState('1');
  const [rangeEnd, setRangeEnd] = useState('');
  const [sinceDate, setSinceDate] = useState('');

  // Options state
  const [quality, setQuality] = useState<VideoQuality>(() => getDefaultQuality());
  const [audioOnly, setAudioOnly] = useState<AudioChoice>(() => getDefaultAudio());
  const [subLangs, setSubLangs] = useState<string[]>(() => getDefaultSubtitleLanguages());
  const [subMode, setSubMode] = useState<'manual' | 'auto'>('manual');
  const [embedCover, setEmbedCover] = useState(true);
  const [embedChapters, setEmbedChapters] = useState(true);
  const [embedTags, setEmbedTags] = useState(true);
  const [includeShorts, setIncludeShorts] = useState(false);
  const [includeLive, setIncludeLive] = useState(false);
  const [skipDownloaded, setSkipDownloaded] = useState(true);
  const [speedLimit, setSpeedLimit] = useState('Unlimited');
  const [retryPasses, setRetryPasses] = useState('3');

  // Shorts and live tabs only exist for channels; for other links the toggles must not trigger a new lookup.
  const lookupShorts = detected === 'channel' && includeShorts;
  const lookupLive = detected === 'channel' && includeLive;

  useEffect(() => {
    const trimmed = batch ? '' : url.trim(); // several links are read one by one when they are added
    if (!trimmed) {
      setInspectState({ status: 'idle' });
      return;
    }
    const controller = new AbortController();
    setInspectState({ status: 'loading' });
    const timer = setTimeout(() => {
      inspect(trimmed, { includeShorts: lookupShorts, includeLive: lookupLive }, controller.signal)
        .then((result) => {
          setInspectState({ status: 'ready', result });
          // Start with everything ticked except what was downloaded before.
          setSelectedIds(result.items.filter((v) => !v.alreadyDownloaded).map((v) => v.id));
        })
        .catch((error: unknown) => {
          if (controller.signal.aborted) return;
          setInspectState({
            status: 'error',
            message:
              error instanceof ApiError || error instanceof Error
                ? error.message
                : 'Could not read this link.',
          });
        });
    }, INSPECT_DELAY_MS);
    return () => {
      clearTimeout(timer);
      controller.abort();
    };
  }, [url, batch, lookupShorts, lookupLive]);

  const result = inspectState.status === 'ready' ? inspectState.result : null;

  const filteredVideos = useMemo(() => {
    if (!result) return [];
    const start = Math.max(1, parseInt(rangeStart, 10) || 1);
    const end = Math.max(start, parseInt(rangeEnd, 10) || Number.MAX_SAFE_INTEGER);
    return result.items.filter((v) => {
      if (v.index < start || v.index > end) return false;
      // Playlist items often have no upload date; an unknown date is never a reason to hide a video.
      if (sinceDate && v.publishedAt && v.publishedAt < sinceDate) return false;
      if (!includeShorts && v.isShort) return false;
      if (!includeLive && v.isLive) return false;
      if (skipDownloaded && v.alreadyDownloaded) return false;
      return true;
    });
  }, [result, rangeStart, rangeEnd, sinceDate, includeShorts, includeLive, skipDownloaded]);

  const toggleVideo = (id: string) => {
    setSelectedIds((prev) =>
      prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]
    );
  };

  const toggleAll = () => {
    const visibleIds = filteredVideos.map((v) => v.id);
    const allSelected = visibleIds.every((id) => selectedIds.includes(id));
    if (allSelected) {
      setSelectedIds((prev) => prev.filter((id) => !visibleIds.includes(id)));
    } else {
      setSelectedIds((prev) => Array.from(new Set([...prev, ...visibleIds])));
    }
  };

  const toggleSubLang = (lang: string) => {
    setSubLangs((prev) =>
      prev.includes(lang) ? prev.filter((l) => l !== lang) : [...prev, lang]
    );
  };

  const selectedCount = filteredVideos.filter((v) => selectedIds.includes(v.id)).length;
  const canSubmit = batch ? parsed.links.length > 0 : result !== null && selectedCount > 0 && !submitting;
  const submitLabel = batch
    ? `Add ${parsed.links.length} ${parsed.links.length === 1 ? 'link' : 'links'} to queue`
    : `Add to queue (${selectedCount})`;

  const handleQueueSubmit = async () => {
    const settings: BatchSettings = {
      quality,
      audioOnly,
      subLangs,
      subMode,
      embedCover,
      embedChapters,
      embedTags,
      includeShorts,
      includeLive,
      skipDownloaded,
      speedLimit,
      retryPasses,
      sinceDate,
    };
    if (batch) {
      if (parsed.links.length > 0) onAddBatch(parsed.links, settings);
      return;
    }
    if (!result || selectedCount === 0 || submitting) return;
    const options = buildDownloadOptions({
      ...settings,
      kind: result.kind,
      rangeStart,
      rangeEnd,
      selectedIds: filteredVideos.filter((v) => selectedIds.includes(v.id)).map((v) => v.id),
    });
    setSubmitting(true);
    try {
      await onAddToQueue({
        url: result.url,
        title: result.title,
        thumbnail: result.thumbnail,
        options,
      });
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl sm:text-2xl font-bold tracking-tight">Download Media</h1>
          <p className="text-xs sm:text-sm text-[var(--muted)] mt-0.5">
            Configure video quality, audio extraction, subtitle tracks, and playlist ranges.
          </p>
        </div>
        <Button
          size="lg"
          icon={<Download className="w-4 h-4" />}
          onClick={handleQueueSubmit}
          disabled={!canSubmit}
        >
          {submitLabel}
        </Button>
      </div>

      {/* URL Input + Preview Card */}
      <div className="tn-card p-4 sm:p-5 space-y-4">
        <SegmentedControl
          size="sm"
          label="How many links"
          value={batch ? 'many' : 'one'}
          onChange={(value) => setBatch(value === 'many')}
          options={[
            { label: 'One link', value: 'one' },
            { label: 'Several links', value: 'many' },
          ]}
        />
        {batch && (
          <div className="space-y-2">
            <label htmlFor="batch-links" className="text-xs font-medium text-[var(--muted)] block">
              YouTube links, one per line (up to {MAX_BATCH_LINKS})
            </label>
            <textarea
              id="batch-links"
              rows={6}
              value={batchText}
              onChange={(e) => setBatchText(e.target.value)}
              spellCheck={false}
              aria-describedby="batch-summary"
              className="tn-input w-full px-3 py-2.5 text-xs sm:text-sm font-mono resize-y"
            />
            <div id="batch-summary" aria-live="polite" className="text-xs text-[var(--muted)] space-y-1">
              <p>
                {parsed.links.length === 0
                  ? 'Videos, playlists and channels can be mixed. Every link uses the options on this page.'
                  : `${parsed.links.length} ${parsed.links.length === 1 ? 'link' : 'links'} ready. Playlists and channels are downloaded whole, up to the server's limit.`}
              </p>
              {parsed.extra > 0 && (
                <p className="text-[var(--warning)]">
                  {parsed.extra} more {parsed.extra === 1 ? 'link is' : 'links are'} left out. Add{' '}
                  {parsed.extra === 1 ? 'it' : 'them'} in a second batch.
                </p>
              )}
              {parsed.rejected.length > 0 && (
                <p className="text-[var(--warning)] break-words">
                  Not a YouTube link: {parsed.rejected.slice(0, 3).map((l) => l.slice(0, 60)).join(', ')}
                  {parsed.rejected.length > 3 && ` and ${parsed.rejected.length - 3} more`}
                </p>
              )}
            </div>
          </div>
        )}
        {!batch && (
          <div className="relative">
            <Link2 className="w-4 h-4 text-[var(--muted)] absolute left-3 top-1/2 -translate-y-1/2" />
            <input
              type="text"
              aria-label="YouTube link to download"
              value={activeUrl}
              onChange={(e) => onUrlChange(e.target.value)}
              onPaste={(e) => {
                const text = e.clipboardData.getData('text');
                if (parseLinks(text).links.length < 2) return;
                e.preventDefault(); // a one-line field would run the links together
                setBatchText(text);
                setBatch(true);
              }}
              placeholder="Paste a YouTube video, playlist, or channel URL..."
              className="tn-input w-full pl-9 pr-28 py-2.5 text-xs sm:text-sm font-mono"
            />
            {(result || detected !== 'unknown') && (
              <span className="absolute right-2.5 top-1/2 -translate-y-1/2">
                <StatusBadge tone="cyan" dot>
                  {(result ? result.kind : detected).toUpperCase()}
                </StatusBadge>
              </span>
            )}
          </div>
        )}

        {/* Detected Preview Card */}
        <LiveStatus>{inspectStatusText(inspectState)}</LiveStatus>
        {!batch && inspectState.status === 'idle' && (
          <p className="text-xs text-[var(--muted)]">
            Paste a link above to see what is in it. Nothing is downloaded until you add it to the queue.
          </p>
        )}
        {inspectState.status === 'loading' && <SkeletonCard />}
        {inspectState.status === 'error' && (
          <Banner tone="error" title="Could not read this link" description={inspectState.message} />
        )}
        {result && (
          <div className="flex flex-col sm:flex-row items-start sm:items-center gap-4 p-3.5 rounded-xl bg-[var(--bg)] border border-[var(--border)]">
            {result.thumbnail && (
              <img
                src={result.thumbnail}
                alt=""
                className="w-full sm:w-44 h-26 rounded-lg object-cover border border-[var(--border)] shrink-0"
              />
            )}
            <div className="flex-1 min-w-0 space-y-1.5">
              <div className="flex flex-wrap items-center gap-2">
                <StatusBadge tone="violet">{result.kind.toUpperCase()}</StatusBadge>
                <span className="text-xs font-mono text-[var(--muted)]">
                  {result.itemCount} {result.itemCount === 1 ? 'video' : 'videos'}
                  {result.truncated && ' (first part shown; the list has more)'}
                </span>
              </div>
              <h2 className="text-base font-semibold truncate">{result.title}</h2>
              {result.channel && (
                <p className="text-xs text-[var(--muted)]">
                  Channel: <span className="text-[var(--text)] font-medium">{result.channel}</span>
                </p>
              )}
            </div>
          </div>
        )}
      </div>

      {/* Main Split: Video Table + Options Panel */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* Playlist / Channel Video Table */}
        {!batch && (
          <div className="lg:col-span-8 tn-card overflow-hidden">
            <div className="p-4 border-b border-[var(--border)] flex flex-wrap items-center justify-between gap-3">
              <div className="flex items-center gap-2">
                <ListVideo className="w-4 h-4 text-[var(--accent)]" />
                <h2 className="text-sm font-semibold">
                  {result?.kind === 'channel' ? 'Channel Videos' : result?.kind === 'video' ? 'Video' : 'Playlist Items'}
                </h2>
                <span className="text-xs font-mono text-[var(--muted)]">
                  ({filteredVideos.length} shown)
                </span>
              </div>

              {/* Range & Since Date Filters */}
              <div className="flex flex-wrap items-center gap-2 text-xs">
                <div className="flex items-center gap-1.5 bg-[var(--bg)] border border-[var(--field-border)] rounded-lg px-2 py-1">
                  <Filter className="w-3.5 h-3.5 text-[var(--muted)]" />
                  <span className="text-[var(--muted)]">Range</span>
                  <input
                    type="number"
                    aria-label="First video of the range"
                    min={1}
                    value={rangeStart}
                    onChange={(e) => setRangeStart(e.target.value)}
                    className="w-10 bg-transparent text-center font-mono rounded"
                  />
                  <span className="text-[var(--muted)]">–</span>
                  <input
                    type="number"
                    aria-label="Last video of the range"
                    min={1}
                    value={rangeEnd}
                    onChange={(e) => setRangeEnd(e.target.value)}
                    className="w-10 bg-transparent text-center font-mono rounded"
                  />
                </div>

                <div className="flex items-center gap-1.5 bg-[var(--bg)] border border-[var(--field-border)] rounded-lg px-2 py-1">
                  <Calendar className="w-3.5 h-3.5 text-[var(--muted)]" />
                  <span className="text-[var(--muted)]">Since</span>
                  <input
                    type="date"
                    aria-label="Only videos since"
                    value={sinceDate}
                    onChange={(e) => setSinceDate(e.target.value)}
                    className="bg-transparent font-mono text-xs rounded"
                  />
                </div>
              </div>
            </div>

            <div className="overflow-x-auto">
              <table className="w-full min-w-[720px] text-left border-collapse">
                <thead>
                  <tr className="border-b border-[var(--border)] text-[11px] font-mono uppercase text-[var(--muted)] bg-[var(--bg)]/60">
                    <th className="py-2.5 px-4 w-10">
                      <button
                        type="button"
                        role="checkbox"
                        aria-checked={
                          selectedCount === 0 ? false : selectedCount === filteredVideos.length ? true : 'mixed'
                        }
                        aria-label="All videos"
                        onClick={toggleAll}
                        className="p-1 -m-1 rounded text-[var(--muted)] hover:text-[var(--accent)] cursor-pointer"
                      >
                        {filteredVideos.length > 0 &&
                        filteredVideos.every((v) => selectedIds.includes(v.id)) ? (
                          <CheckSquare className="w-4 h-4 text-[var(--accent)]" />
                        ) : (
                          <Square className="w-4 h-4" />
                        )}
                      </button>
                    </th>
                    <th className="py-2.5 px-2 w-10">#</th>
                    <th className="py-2.5 px-3">Video</th>
                    <th className="py-2.5 px-3">Length</th>
                    <th className="py-2.5 px-3">Est. Size</th>
                    <th className="py-2.5 px-3">Captions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--border)] text-sm">
                  {filteredVideos.length === 0 && (
                    <tr>
                      <td colSpan={6} className="py-8 px-4 text-center text-xs text-[var(--muted)]">
                        {result
                          ? 'No videos match the current filters.'
                          : 'The videos will appear here once the link is read.'}
                      </td>
                    </tr>
                  )}
                  {filteredVideos.map((v) => {
                    const checked = selectedIds.includes(v.id);
                    return (
                      <tr
                        key={v.id}
                        onClick={() => toggleVideo(v.id)}
                        className={`cursor-pointer transition-colors ${
                          checked ? 'bg-[var(--accent)]/5' : 'hover:bg-[var(--elevated)]/40'
                        }`}
                      >
                        <td className="py-3 px-4">
                          {/* The row takes clicks anywhere; this is the same switch for the keyboard. */}
                          <button
                            type="button"
                            role="checkbox"
                            aria-checked={checked}
                            aria-label={v.title}
                            onClick={(e) => {
                              e.stopPropagation(); // or the row would switch it back
                              toggleVideo(v.id);
                            }}
                            className="block p-1 -m-1 rounded cursor-pointer"
                          >
                            {checked ? (
                              <CheckSquare className="w-4 h-4 text-[var(--accent)]" />
                            ) : (
                              <Square className="w-4 h-4 text-[var(--muted)]" />
                            )}
                          </button>
                        </td>
                        <td className="py-3 px-2 font-mono text-xs text-[var(--muted)]">
                          {String(v.index).padStart(2, '0')}
                        </td>
                        <td className="py-3 px-3">
                          <div className="flex items-center gap-3">
                            {v.thumbnail && (
                              <img
                                src={v.thumbnail}
                                alt=""
                                className="w-12 h-8 rounded object-cover border border-[var(--border)] shrink-0 hidden sm:block"
                              />
                            )}
                            <div className="min-w-0">
                              <div className="font-medium text-xs sm:text-sm truncate max-w-[260px] sm:max-w-[340px]">
                                {v.title}
                              </div>
                              <div className="text-[11px] font-mono text-[var(--muted)]">
                                {v.publishedAt || '—'}
                                {v.isShort && ' · Short'}
                                {v.isLive && ' · Live'}
                              </div>
                            </div>
                          </div>
                        </td>
                        <td className="py-3 px-3 font-mono text-xs">{v.duration}</td>
                        <td className="py-3 px-3 font-mono text-xs text-[var(--muted)]">
                          {v.sizeEstimate || '—'}
                        </td>
                        <td className="py-3 px-3">
                          {v.hasCaptions === null ? (
                            <StatusBadge tone="neutral">—</StatusBadge>
                          ) : v.hasCaptions ? (
                            <StatusBadge tone="success">Yes</StatusBadge>
                          ) : (
                            <StatusBadge tone="neutral">None</StatusBadge>
                          )}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {/* Options Panel */}
        <div className={`${batch ? 'lg:col-span-12' : 'lg:col-span-4'} tn-card p-5 space-y-5`}>
          <div className="flex items-center gap-2 pb-3 border-b border-[var(--border)]">
            <Sliders className="w-4 h-4 text-[var(--accent)]" />
            <h2 className="text-base font-semibold">Download Options</h2>
          </div>

          {/* Quality */}
          <div className="space-y-2">
            <span className="text-xs font-medium text-[var(--muted)]">Video Quality</span>
            <ChoiceGroup label="Video quality">
              {(['Best', '1080p', '720p', '480p', '360p'] as const).map((q) => (
                <Chip
                  key={q}
                  mono
                  selected={quality === q && audioOnly === 'Off'}
                  onClick={() => {
                    setQuality(q);
                    setAudioOnly('Off');
                  }}
                >
                  {q}
                </Chip>
              ))}
            </ChoiceGroup>
          </div>

          {/* Audio Only */}
          <div className="space-y-2">
            <span className="text-xs font-medium text-[var(--muted)]">Audio Only</span>
            <div>
              <SegmentedControl
                size="sm"
                label="Audio only"
                value={audioOnly}
                onChange={setAudioOnly}
                options={[
                  { label: 'Off (Video)', value: 'Off' },
                  { label: 'MP3', value: 'MP3' },
                  { label: 'M4A', value: 'M4A' },
                ]}
              />
            </div>
          </div>

          {/* Subtitles */}
          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <span className="text-xs font-medium text-[var(--muted)]">Subtitles</span>
              <SegmentedControl
                size="sm"
                label="Kind of subtitles"
                value={subMode}
                onChange={setSubMode}
                options={[
                  { label: 'Manual', value: 'manual' },
                  { label: 'Auto', value: 'auto' },
                ]}
              />
            </div>
            <ChoiceGroup label="Subtitle languages">
              {['en', 'en-US', 'es', 'de', 'ja'].map((lang) => (
                <Chip
                  key={lang}
                  mono
                  selected={subLangs.includes(lang)}
                  onClick={() => toggleSubLang(lang)}
                >
                  {lang}
                </Chip>
              ))}
            </ChoiceGroup>
          </div>

          {/* Embed & Channel Toggles */}
          <div className="space-y-3 pt-2 border-t border-[var(--border)]">
            <Toggle
              label="Embed cover art"
              checked={embedCover}
              onChange={setEmbedCover}
            />
            <Toggle
              label="Embed chapters & tags"
              checked={embedChapters && embedTags}
              onChange={(v) => {
                setEmbedChapters(v);
                setEmbedTags(v);
              }}
            />
            <Toggle
              label="Include Shorts"
              checked={includeShorts}
              onChange={setIncludeShorts}
            />
            <Toggle
              label="Include Live streams"
              checked={includeLive}
              onChange={setIncludeLive}
            />
            <Toggle
              label="Skip already downloaded"
              checked={skipDownloaded}
              onChange={setSkipDownloaded}
            />
          </div>

          {/* Speed Limit & Retries */}
          <div className="grid grid-cols-2 gap-3 pt-2 border-t border-[var(--border)]">
            <label className="block">
              <span className="text-[11px] font-medium text-[var(--muted)] block mb-1">Speed limit</span>
              <select
                value={speedLimit}
                onChange={(e) => setSpeedLimit(e.target.value)}
                className="tn-input w-full px-2.5 py-1.5 text-xs font-mono"
              >
                <option>Unlimited</option>
                <option>10 MB/s</option>
                <option>5 MB/s</option>
                <option>2 MB/s</option>
              </select>
            </label>
            <label className="block">
              <span className="text-[11px] font-medium text-[var(--muted)] block mb-1">Retry passes</span>
              <select
                value={retryPasses}
                onChange={(e) => setRetryPasses(e.target.value)}
                className="tn-input w-full px-2.5 py-1.5 text-xs font-mono"
              >
                <option>3</option>
                <option>5</option>
                <option>10</option>
              </select>
            </label>
          </div>

          <Button
            className="w-full"
            size="lg"
            icon={<Download className="w-4 h-4" />}
            onClick={handleQueueSubmit}
            disabled={!canSubmit}
          >
            {submitLabel}
          </Button>
        </div>
      </div>
    </div>
  );
};
