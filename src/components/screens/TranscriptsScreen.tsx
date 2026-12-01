import React, { useState } from 'react';
import {
  CaptionsOff,
  Check,
  ChevronDown,
  ChevronUp,
  Copy,
  Download,
  FileText,
  Link2,
  Search,
} from 'lucide-react';
import { MOCK_TRANSCRIPT_RESULTS, SAMPLE_PLAYLIST_URL } from '../../data/mockData';
import { TranscriptStatus } from '../../types/nextube';
import {
  BadgeTone,
  Banner,
  Button,
  Chip,
  EmptyState,
  StatusBadge,
  Toggle,
} from '../ui/Primitives';

interface TranscriptsScreenProps {
  url: string;
  onUrlChange: (url: string) => void;
  onToast: (title: string, description?: string) => void;
}

export const TranscriptsScreen: React.FC<TranscriptsScreenProps> = ({
  url,
  onUrlChange,
  onToast,
}) => {
  const [activeUrl, setActiveUrl] = useState(url || SAMPLE_PLAYLIST_URL);
  const [langPriority, setLangPriority] = useState<string[]>(['en', 'en-US']);
  const [anyLanguage, setAnyLanguage] = useState(false);
  const [format, setFormat] = useState<'TXT' | 'MD' | 'JSON' | 'SRT' | 'VTT'>('MD');
  const [includeTimestamps, setIncludeTimestamps] = useState(true);
  const [combineFile, setCombineFile] = useState(true);
  const [advancedOpen, setAdvancedOpen] = useState(false);
  const [workers, setWorkers] = useState('4');
  const [delayMs, setDelayMs] = useState('350');
  const [retries, setRetries] = useState('3');
  const [proxy, setProxy] = useState('');

  const [selectedId, setSelectedId] = useState(MOCK_TRANSCRIPT_RESULTS[0].id);
  const [searchQuery, setSearchQuery] = useState('');
  const [showBlockedBanner, setShowBlockedBanner] = useState(true);
  const [copied, setCopied] = useState(false);

  const selectedVideo =
    MOCK_TRANSCRIPT_RESULTS.find((v) => v.id === selectedId) || MOCK_TRANSCRIPT_RESULTS[0];

  const statusTone = (status: TranscriptStatus): BadgeTone => {
    switch (status) {
      case 'ok':
        return 'success';
      case 'cached':
        return 'cyan';
      case 'no captions':
        return 'neutral';
      case 'blocked':
        return 'warning';
      case 'age restricted':
        return 'violet';
      case 'error':
        return 'error';
    }
  };

  const toggleLang = (lang: string) => {
    setLangPriority((prev) =>
      prev.includes(lang) ? prev.filter((l) => l !== lang) : [...prev, lang]
    );
  };

  const filteredCues = selectedVideo.cues.filter((c) =>
    c.text.toLowerCase().includes(searchQuery.toLowerCase())
  );

  const handleCopyTranscript = () => {
    const text = filteredCues
      .map((c) => (includeTimestamps ? `[${c.time}] ${c.text}` : c.text))
      .join('\n');
    navigator.clipboard?.writeText(text).catch(() => {});
    setCopied(true);
    onToast('Transcript copied', `${filteredCues.length} lines copied as ${format}`);
    setTimeout(() => setCopied(false), 1800);
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl sm:text-2xl font-bold tracking-tight">Transcripts &amp; Captions</h1>
          <p className="text-xs sm:text-sm text-[var(--muted)] mt-0.5">
            Batch-fetch YouTube subtitles and export clean, searchable study transcripts.
          </p>
        </div>
        <Button
          icon={<Download className="w-4 h-4" />}
          onClick={() =>
            onToast(
              'Exported transcripts',
              combineFile
                ? `Saved combined_transcript.${format.toLowerCase()}`
                : `Saved 2 files as ${format}`
            )
          }
        >
          Export {combineFile ? 'Combined' : 'All'} (.{format.toLowerCase()})
        </Button>
      </div>

      {showBlockedBanner && (
        <Banner
          tone="warning"
          title="Blocked by YouTube on 1 video — retry later"
          description="YouTube rate-limited caption requests for 06. Rate Limited Lecture Mirror. Increase request delay or retry in 5 minutes."
          action={
            <Button
              variant="outline"
              size="sm"
              onClick={() => onToast('Retrying blocked video', 'Queued caption retry with 1200ms delay')}
            >
              Retry later
            </Button>
          }
          onDismiss={() => setShowBlockedBanner(false)}
        />
      )}

      {/* Configuration Card */}
      <div className="tn-card p-4 sm:p-5 space-y-4">
        <div className="flex flex-col sm:flex-row gap-2">
          <div className="relative flex-1">
            <Link2 className="w-4 h-4 text-[var(--muted)] absolute left-3 top-1/2 -translate-y-1/2" />
            <input
              type="text"
              value={activeUrl}
              onChange={(e) => {
                setActiveUrl(e.target.value);
                onUrlChange(e.target.value);
              }}
              placeholder="Paste YouTube video or playlist URL..."
              className="tn-input w-full pl-9 pr-3 py-2 text-xs sm:text-sm font-mono"
            />
          </div>
          <Button
            onClick={() => onToast('Fetching captions', 'Resolved 6 videos in playlist')}
          >
            Fetch Transcripts
          </Button>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4 pt-2 border-t border-[var(--border)]">
          {/* Language Priority */}
          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <span className="text-xs font-medium text-[var(--muted)]">Language Priority</span>
              <Toggle label="Any" checked={anyLanguage} onChange={setAnyLanguage} />
            </div>
            <div className="flex flex-wrap gap-1.5">
              {['en', 'en-US', 'es', 'de', 'ja', 'fr'].map((lang) => (
                <Chip
                  key={lang}
                  mono
                  selected={!anyLanguage && langPriority.includes(lang)}
                  onClick={() => {
                    setAnyLanguage(false);
                    toggleLang(lang);
                  }}
                >
                  {lang}
                </Chip>
              ))}
            </div>
          </div>

          {/* Format */}
          <div className="space-y-2">
            <span className="text-xs font-medium text-[var(--muted)] block">Output Format</span>
            <div className="flex flex-wrap gap-1.5">
              {(['TXT', 'MD', 'JSON', 'SRT', 'VTT'] as const).map((fmt) => (
                <Chip key={fmt} mono selected={format === fmt} onClick={() => setFormat(fmt)}>
                  {fmt}
                </Chip>
              ))}
            </div>
          </div>

          {/* Toggles */}
          <div className="space-y-2.5">
            <Toggle
              label="Include timestamps"
              checked={includeTimestamps}
              onChange={setIncludeTimestamps}
            />
            <Toggle
              label="Combine into one file"
              checked={combineFile}
              onChange={setCombineFile}
            />
          </div>
        </div>

        {/* Advanced Settings Collapsible */}
        <div className="pt-2 border-t border-[var(--border)]">
          <button
            type="button"
            onClick={() => setAdvancedOpen((v) => !v)}
            className="inline-flex items-center gap-1.5 text-xs font-medium text-[var(--muted)] hover:text-[var(--text)] cursor-pointer"
          >
            {advancedOpen ? <ChevronUp className="w-3.5 h-3.5" /> : <ChevronDown className="w-3.5 h-3.5" />}
            Advanced settings (workers, delay, retries, proxy)
          </button>
          {advancedOpen && (
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 mt-3">
              <div>
                <label className="text-[11px] text-[var(--muted)] block mb-1">Workers</label>
                <input
                  type="number"
                  value={workers}
                  onChange={(e) => setWorkers(e.target.value)}
                  className="tn-input w-full px-2.5 py-1.5 text-xs font-mono"
                />
              </div>
              <div>
                <label className="text-[11px] text-[var(--muted)] block mb-1">Delay (ms)</label>
                <input
                  type="number"
                  value={delayMs}
                  onChange={(e) => setDelayMs(e.target.value)}
                  className="tn-input w-full px-2.5 py-1.5 text-xs font-mono"
                />
              </div>
              <div>
                <label className="text-[11px] text-[var(--muted)] block mb-1">Retries</label>
                <input
                  type="number"
                  value={retries}
                  onChange={(e) => setRetries(e.target.value)}
                  className="tn-input w-full px-2.5 py-1.5 text-xs font-mono"
                />
              </div>
              <div>
                <label className="text-[11px] text-[var(--muted)] block mb-1">HTTP/SOCKS Proxy</label>
                <input
                  type="text"
                  value={proxy}
                  onChange={(e) => setProxy(e.target.value)}
                  placeholder="socks5://user:pass@proxy.example.com:1080"
                  className="tn-input w-full px-2.5 py-1.5 text-xs font-mono"
                />
              </div>
            </div>
          )}
        </div>
      </div>

      {/* Split View: Status Table + Transcript Viewer */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* Status Table */}
        <div className="lg:col-span-5 tn-card overflow-hidden">
          <div className="px-4 py-3 border-b border-[var(--border)] flex items-center justify-between">
            <span className="text-sm font-semibold">Video Status (6)</span>
            <span className="text-[11px] font-mono text-[var(--muted)]">Click row to inspect</span>
          </div>
          <div className="divide-y divide-[var(--border)]">
            {MOCK_TRANSCRIPT_RESULTS.map((item) => {
              const active = item.id === selectedVideo.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => setSelectedId(item.id)}
                  className={`w-full text-left px-4 py-3 flex items-center justify-between gap-3 transition-colors cursor-pointer ${
                    active ? 'bg-[var(--accent)]/10' : 'hover:bg-[var(--elevated)]/40'
                  }`}
                >
                  <div className="min-w-0">
                    <div className="text-xs sm:text-sm font-medium truncate">{item.title}</div>
                    <div className="text-[11px] font-mono text-[var(--muted)] mt-0.5">
                      {item.duration} · {item.language} · {item.wordCount} words
                    </div>
                  </div>
                  <StatusBadge tone={statusTone(item.status)} dot>
                    {item.status}
                  </StatusBadge>
                </button>
              );
            })}
          </div>
        </div>

        {/* Transcript Viewer */}
        <div className="lg:col-span-7 tn-card overflow-hidden">
          <div className="p-4 border-b border-[var(--border)] flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <div className="min-w-0">
              <div className="flex items-center gap-2">
                <FileText className="w-4 h-4 text-[var(--accent)] shrink-0" />
                <h2 className="text-sm font-semibold truncate">{selectedVideo.title}</h2>
              </div>
              <div className="text-[11px] font-mono text-[var(--muted)] mt-0.5">
                Format: {format} · Timestamps: {includeTimestamps ? 'ON' : 'OFF'}
              </div>
            </div>
            <div className="flex items-center gap-2">
              <Button
                variant="outline"
                size="sm"
                icon={copied ? <Check className="w-3.5 h-3.5 text-[var(--success)]" /> : <Copy className="w-3.5 h-3.5" />}
                onClick={handleCopyTranscript}
                disabled={selectedVideo.cues.length === 0}
              >
                {copied ? 'Copied' : 'Copy'}
              </Button>
              <Button
                size="sm"
                icon={<Download className="w-3.5 h-3.5" />}
                disabled={selectedVideo.cues.length === 0}
                onClick={() =>
                  onToast('Transcript exported', `${selectedVideo.title}.${format.toLowerCase()}`)
                }
              >
                Export
              </Button>
            </div>
          </div>

          {selectedVideo.cues.length === 0 ? (
            <div className="p-8">
              <EmptyState
                icon={<CaptionsOff className="w-6 h-6 text-[var(--warning)]" />}
                title={
                  selectedVideo.status === 'no captions'
                    ? 'Captions disabled by creator'
                    : `Transcript unavailable (${selectedVideo.status})`
                }
                description={
                  selectedVideo.status === 'age restricted'
                    ? 'This video requires authentication. Upload cookies.txt in Settings → Cookies to fetch captions.'
                    : 'No manual or auto-generated subtitle tracks were returned for this video.'
                }
              />
            </div>
          ) : (
            <div className="p-4 space-y-3">
              <div className="relative">
                <Search className="w-4 h-4 text-[var(--muted)] absolute left-3 top-1/2 -translate-y-1/2" />
                <input
                  type="text"
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  placeholder="Search inside transcript..."
                  className="tn-input w-full pl-9 pr-3 py-1.5 text-xs sm:text-sm"
                />
              </div>

              <div className="space-y-2 max-h-[380px] overflow-y-auto pr-1">
                {filteredCues.map((cue, idx) => (
                  <div
                    key={idx}
                    className="flex items-start gap-3 p-2.5 rounded-lg bg-[var(--bg)] border border-[var(--border)] hover:border-[var(--accent)]/40 transition-colors"
                  >
                    {includeTimestamps && (
                      <span className="text-xs font-mono text-[var(--accent)] shrink-0 pt-0.5 select-none">
                        [{cue.time}]
                      </span>
                    )}
                    <p className="text-xs sm:text-sm text-[var(--text)] leading-relaxed">
                      {cue.text}
                    </p>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
