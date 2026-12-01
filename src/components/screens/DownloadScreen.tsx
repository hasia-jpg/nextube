import React, { useMemo, useState } from 'react';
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
import {
  detectYoutubeUrlType,
  SAMPLE_PLAYLIST_URL,
  SAMPLE_PLAYLIST_VIDEOS,
  THUMBNAILS,
} from '../../data/mockData';
import { QueueJob } from '../../types/nextube';
import {
  Button,
  Chip,
  SegmentedControl,
  StatusBadge,
  Toggle,
} from '../ui/Primitives';

interface DownloadScreenProps {
  url: string;
  onUrlChange: (url: string) => void;
  onAddToQueue: (job: QueueJob) => void;
}

export const DownloadScreen: React.FC<DownloadScreenProps> = ({
  url,
  onUrlChange,
  onAddToQueue,
}) => {
  const activeUrl = url || SAMPLE_PLAYLIST_URL;
  const detected = detectYoutubeUrlType(activeUrl);

  const [selectedIds, setSelectedIds] = useState<string[]>(['v2', 'v3', 'v4']);
  const [rangeStart, setRangeStart] = useState('1');
  const [rangeEnd, setRangeEnd] = useState('7');
  const [sinceDate, setSinceDate] = useState('2025-01-01');

  // Options state
  const [quality, setQuality] = useState<'Best' | '1080p' | '720p' | '480p' | '360p'>('1080p');
  const [audioOnly, setAudioOnly] = useState<'Off' | 'MP3' | 'M4A'>('Off');
  const [subLangs, setSubLangs] = useState<string[]>(['en']);
  const [subMode, setSubMode] = useState<'manual' | 'auto'>('manual');
  const [embedCover, setEmbedCover] = useState(true);
  const [embedChapters, setEmbedChapters] = useState(true);
  const [embedTags, setEmbedTags] = useState(true);
  const [includeShorts, setIncludeShorts] = useState(false);
  const [includeLive, setIncludeLive] = useState(false);
  const [skipDownloaded, setSkipDownloaded] = useState(true);
  const [speedLimit, setSpeedLimit] = useState('Unlimited');
  const [retryPasses, setRetryPasses] = useState('3');

  const filteredVideos = useMemo(() => {
    const start = Math.max(1, parseInt(rangeStart, 10) || 1);
    const end = Math.max(start, parseInt(rangeEnd, 10) || 999);
    return SAMPLE_PLAYLIST_VIDEOS.filter((v) => {
      if (v.index < start || v.index > end) return false;
      if (sinceDate && v.publishedAt < sinceDate) return false;
      if (!includeShorts && v.isShort) return false;
      if (!includeLive && v.isLive) return false;
      if (skipDownloaded && v.alreadyDownloaded) return false;
      return true;
    });
  }, [rangeStart, rangeEnd, sinceDate, includeShorts, includeLive, skipDownloaded]);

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

  const handleQueueSubmit = () => {
    const count = filteredVideos.filter((v) => selectedIds.includes(v.id)).length || 1;
    const formatSummary =
      audioOnly !== 'Off'
        ? `Audio ${audioOnly}`
        : `${quality} MP4${subLangs.length ? ` + ${subLangs.join(',')} Subs` : ''}`;

    const newJob: QueueJob = {
      id: `job-${Date.now().toString().slice(-4)}`,
      title: `Bro Code / Java Masterclass (${count} selected)`,
      sourceType:
        detected === 'channel' ? 'Channel' : detected === 'video' ? 'Video' : 'Playlist',
      sourceUrl: activeUrl,
      formatLabel: formatSummary,
      progress: 4,
      speed: '12.4 MB/s',
      eta: '01:12',
      state: 'running',
      createdAt: 'Just now',
      thumbnail: THUMBNAILS.code1,
      logs: [
        `[nextube] Queued ${count} item(s) with quality=${quality}, audioOnly=${audioOnly}`,
        `[yt-dlp] Options: chapters=${embedChapters} tags=${embedTags} retries=${retryPasses} limit=${speedLimit}`,
        `[download] Starting stream fetch...`,
      ],
    };
    onAddToQueue(newJob);
  };

  const selectedCount = filteredVideos.filter((v) => selectedIds.includes(v.id)).length;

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
        >
          Add to queue ({selectedCount})
        </Button>
      </div>

      {/* URL Input + Preview Card */}
      <div className="tn-card p-4 sm:p-5 space-y-4">
        <div className="relative">
          <Link2 className="w-4 h-4 text-[var(--muted)] absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={activeUrl}
            onChange={(e) => onUrlChange(e.target.value)}
            placeholder="Paste a YouTube video, playlist, or channel URL..."
            className="tn-input w-full pl-9 pr-28 py-2.5 text-xs sm:text-sm font-mono"
          />
          <span className="absolute right-2.5 top-1/2 -translate-y-1/2">
            <StatusBadge tone="cyan" dot>
              {detected === 'unknown' ? 'PLAYLIST' : detected.toUpperCase()}
            </StatusBadge>
          </span>
        </div>

        {/* Detected Preview Card */}
        <div className="flex flex-col sm:flex-row items-start sm:items-center gap-4 p-3.5 rounded-xl bg-[var(--bg)] border border-[var(--border)]">
          <img
            src={THUMBNAILS.code1}
            alt="Bro Code Java Course"
            className="w-full sm:w-44 h-26 rounded-lg object-cover border border-[var(--border)] shrink-0"
          />
          <div className="flex-1 min-w-0 space-y-1.5">
            <div className="flex flex-wrap items-center gap-2">
              <StatusBadge tone="violet">PLAYLIST</StatusBadge>
              <span className="text-xs font-mono text-[var(--muted)]">
                7 videos · 2h 49m total
              </span>
            </div>
            <h2 className="text-base font-semibold truncate">
              Java Full Course for Free (JDK 21 Edition)
            </h2>
            <p className="text-xs text-[var(--muted)]">
              Channel: <span className="text-[var(--text)] font-medium">Bro Code</span> · Updated
              Jan 2025
            </p>
          </div>
        </div>
      </div>

      {/* Main Split: Video Table + Options Panel */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* Playlist / Channel Video Table */}
        <div className="lg:col-span-8 tn-card overflow-hidden">
          <div className="p-4 border-b border-[var(--border)] flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-2">
              <ListVideo className="w-4 h-4 text-[var(--accent)]" />
              <span className="text-sm font-semibold">Playlist Items</span>
              <span className="text-xs font-mono text-[var(--muted)]">
                ({filteredVideos.length} shown)
              </span>
            </div>

            {/* Range & Since Date Filters */}
            <div className="flex flex-wrap items-center gap-2 text-xs">
              <div className="flex items-center gap-1.5 bg-[var(--bg)] border border-[var(--border)] rounded-lg px-2 py-1">
                <Filter className="w-3.5 h-3.5 text-[var(--muted)]" />
                <span className="text-[var(--muted)]">Range</span>
                <input
                  type="number"
                  min={1}
                  value={rangeStart}
                  onChange={(e) => setRangeStart(e.target.value)}
                  className="w-10 bg-transparent text-center font-mono focus:outline-none"
                />
                <span className="text-[var(--muted)]">–</span>
                <input
                  type="number"
                  min={1}
                  value={rangeEnd}
                  onChange={(e) => setRangeEnd(e.target.value)}
                  className="w-10 bg-transparent text-center font-mono focus:outline-none"
                />
              </div>

              <div className="flex items-center gap-1.5 bg-[var(--bg)] border border-[var(--border)] rounded-lg px-2 py-1">
                <Calendar className="w-3.5 h-3.5 text-[var(--muted)]" />
                <span className="text-[var(--muted)]">Since</span>
                <input
                  type="date"
                  value={sinceDate}
                  onChange={(e) => setSinceDate(e.target.value)}
                  className="bg-transparent font-mono text-xs focus:outline-none"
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
                      onClick={toggleAll}
                      className="text-[var(--muted)] hover:text-[var(--accent)] cursor-pointer"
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
                        {checked ? (
                          <CheckSquare className="w-4 h-4 text-[var(--accent)]" />
                        ) : (
                          <Square className="w-4 h-4 text-[var(--muted)]" />
                        )}
                      </td>
                      <td className="py-3 px-2 font-mono text-xs text-[var(--muted)]">
                        {String(v.index).padStart(2, '0')}
                      </td>
                      <td className="py-3 px-3">
                        <div className="flex items-center gap-3">
                          <img
                            src={v.thumbnail}
                            alt={v.title}
                            className="w-12 h-8 rounded object-cover border border-[var(--border)] shrink-0 hidden sm:block"
                          />
                          <div className="min-w-0">
                            <div className="font-medium text-xs sm:text-sm truncate max-w-[260px] sm:max-w-[340px]">
                              {v.title}
                            </div>
                            <div className="text-[11px] font-mono text-[var(--muted)]">
                              {v.publishedAt}
                              {v.isShort && ' · Short'}
                              {v.isLive && ' · Live'}
                            </div>
                          </div>
                        </div>
                      </td>
                      <td className="py-3 px-3 font-mono text-xs">{v.duration}</td>
                      <td className="py-3 px-3 font-mono text-xs text-[var(--muted)]">
                        {v.sizeEstimate}
                      </td>
                      <td className="py-3 px-3">
                        {v.hasCaptions ? (
                          <StatusBadge tone="success">EN</StatusBadge>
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

        {/* Options Panel */}
        <div className="lg:col-span-4 tn-card p-5 space-y-5">
          <div className="flex items-center gap-2 pb-3 border-b border-[var(--border)]">
            <Sliders className="w-4 h-4 text-[var(--accent)]" />
            <h2 className="text-base font-semibold">Download Options</h2>
          </div>

          {/* Quality */}
          <div className="space-y-2">
            <label className="text-xs font-medium text-[var(--muted)]">Video Quality</label>
            <div className="flex flex-wrap gap-1.5">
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
            </div>
          </div>

          {/* Audio Only */}
          <div className="space-y-2">
            <label className="text-xs font-medium text-[var(--muted)]">Audio Only</label>
            <div>
              <SegmentedControl
                size="sm"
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
              <label className="text-xs font-medium text-[var(--muted)]">Subtitles</label>
              <SegmentedControl
                size="sm"
                value={subMode}
                onChange={setSubMode}
                options={[
                  { label: 'Manual', value: 'manual' },
                  { label: 'Auto', value: 'auto' },
                ]}
              />
            </div>
            <div className="flex flex-wrap gap-1.5">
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
            </div>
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
            <div>
              <label className="text-[11px] font-medium text-[var(--muted)] block mb-1">
                Speed limit
              </label>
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
            </div>
            <div>
              <label className="text-[11px] font-medium text-[var(--muted)] block mb-1">
                Retry passes
              </label>
              <select
                value={retryPasses}
                onChange={(e) => setRetryPasses(e.target.value)}
                className="tn-input w-full px-2.5 py-1.5 text-xs font-mono"
              >
                <option>3</option>
                <option>5</option>
                <option>10</option>
              </select>
            </div>
          </div>

          <Button
            className="w-full"
            size="lg"
            icon={<Download className="w-4 h-4" />}
            onClick={handleQueueSubmit}
          >
            Add to queue ({selectedCount})
          </Button>
        </div>
      </div>
    </div>
  );
};
