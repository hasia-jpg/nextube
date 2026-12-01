import React, { useState } from 'react';
import {
  Archive,
  Code2,
  Download,
  ExternalLink,
  FileCode,
  FolderGit2,
  Link2,
  ScanText,
  Sparkles,
  Star,
} from 'lucide-react';
import { MOCK_CODE_ITEMS, SAMPLE_PLAYLIST_URL } from '../../data/mockData';
import {
  Button,
  Chip,
  CodeBlock,
  StatusBadge,
  Toggle,
} from '../ui/Primitives';

interface CodeExtractorScreenProps {
  url: string;
  onUrlChange: (url: string) => void;
  onToast: (title: string, description?: string) => void;
}

export const CodeExtractorScreen: React.FC<CodeExtractorScreenProps> = ({
  url,
  onUrlChange,
  onToast,
}) => {
  const [activeUrl, setActiveUrl] = useState(url || SAMPLE_PLAYLIST_URL);
  const [language, setLanguage] = useState<'Auto-detect' | 'Java' | 'Python' | 'JavaScript' | 'C++'>('Auto-detect');
  const [range, setRange] = useState('1-10');
  const [wrapInClass, setWrapInClass] = useState(false);
  const [searchComments, setSearchComments] = useState(true);
  const [selectedId, setSelectedId] = useState(MOCK_CODE_ITEMS[0].id);
  const [showDescriptionFallback, setShowDescriptionFallback] = useState(false);

  const selectedItem =
    MOCK_CODE_ITEMS.find((c) => c.id === selectedId) || MOCK_CODE_ITEMS[0];

  const repos = MOCK_CODE_ITEMS.filter((c) => c.githubRepo).map((c) => c.githubRepo!);

  const displayedCode =
    wrapInClass && selectedItem.code && !selectedItem.code.includes('class ')
      ? `public class ExtractedSnippet {\n${selectedItem.code
          .split('\n')
          .map((l) => '    ' + l)
          .join('\n')}\n}`
      : selectedItem.code;

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl sm:text-2xl font-bold tracking-tight">Code Extractor</h1>
          <p className="text-xs sm:text-sm text-[var(--muted)] mt-0.5">
            Extract source code snippets and GitHub repos from descriptions and pinned comments.
          </p>
        </div>
        <Button
          icon={<Archive className="w-4 h-4" />}
          onClick={() =>
            onToast('Packaged ZIP archive', 'Downloaded brocode-java-extracted-code.zip (3 files)')
          }
        >
          Download all as ZIP
        </Button>
      </div>

      {/* Extractor Controls */}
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
            icon={<Sparkles className="w-4 h-4" />}
            onClick={() =>
              onToast('Scanned 4 videos', 'Found 3 code blocks and 2 linked GitHub repositories')
            }
          >
            Extract Code
          </Button>
        </div>

        <div className="flex flex-wrap items-center justify-between gap-4 pt-2 border-t border-[var(--border)]">
          <div className="flex flex-wrap items-center gap-1.5">
            <span className="text-xs text-[var(--muted)] mr-1">Language:</span>
            {(['Auto-detect', 'Java', 'Python', 'JavaScript', 'C++'] as const).map((lang) => (
              <Chip
                key={lang}
                mono
                selected={language === lang}
                onClick={() => setLanguage(lang)}
              >
                {lang}
              </Chip>
            ))}
          </div>

          <div className="flex flex-wrap items-center gap-4">
            <div className="flex items-center gap-1.5 text-xs">
              <span className="text-[var(--muted)]">Range:</span>
              <input
                type="text"
                value={range}
                onChange={(e) => setRange(e.target.value)}
                className="tn-input w-16 px-2 py-1 text-xs font-mono text-center"
              />
            </div>
            <Toggle label="Wrap in class" checked={wrapInClass} onChange={setWrapInClass} />
            <Toggle
              label="Search comments"
              checked={searchComments}
              onChange={setSearchComments}
            />
          </div>
        </div>
      </div>

      {/* Main Split: Video List + VS Code Editor */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* Videos Found */}
        <div className="lg:col-span-4 space-y-4">
          <div className="tn-card overflow-hidden">
            <div className="px-4 py-3 border-b border-[var(--border)] flex items-center justify-between">
              <span className="text-sm font-semibold">Scanned Videos</span>
              <StatusBadge tone="cyan">{MOCK_CODE_ITEMS.length} items</StatusBadge>
            </div>
            <div className="divide-y divide-[var(--border)]">
              {MOCK_CODE_ITEMS.map((item) => {
                const active = item.id === selectedItem.id;
                return (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => {
                      setSelectedId(item.id);
                      setShowDescriptionFallback(false);
                    }}
                    className={`w-full text-left p-3.5 transition-colors cursor-pointer space-y-1.5 ${
                      active ? 'bg-[var(--accent)]/10' : 'hover:bg-[var(--elevated)]/40'
                    }`}
                  >
                    <div className="text-xs sm:text-sm font-medium line-clamp-1">
                      {item.videoTitle}
                    </div>
                    <div className="flex flex-wrap items-center gap-1.5">
                      {item.source ? (
                        <StatusBadge
                          tone={
                            item.source === 'Pinned comment'
                              ? 'cyan'
                              : item.source === 'Description'
                                ? 'violet'
                                : 'success'
                          }
                        >
                          {item.source}
                        </StatusBadge>
                      ) : (
                        <StatusBadge tone="neutral">No text code</StatusBadge>
                      )}
                      <span className="text-[11px] font-mono text-[var(--muted)]">
                        {item.language} · {item.duration}
                      </span>
                    </div>
                  </button>
                );
              })}
            </div>
          </div>

          {/* Linked Resources (GitHub Repos) */}
          <div className="tn-card p-4 space-y-3">
            <div className="flex items-center gap-2">
              <FolderGit2 className="w-4 h-4 text-[var(--secondary)]" />
              <h3 className="text-sm font-semibold">Linked Resources</h3>
            </div>
            <div className="space-y-2.5">
              {repos.map((repo) => (
                <div
                  key={repo.name}
                  className="p-3 rounded-xl bg-[var(--bg)] border border-[var(--border)] space-y-2"
                >
                  <div className="flex items-start justify-between gap-2">
                    <a
                      href={repo.url}
                      target="_blank"
                      rel="noreferrer"
                      className="text-xs font-mono font-semibold text-[var(--accent)] hover:underline inline-flex items-center gap-1"
                    >
                      {repo.name}
                      <ExternalLink className="w-3 h-3" />
                    </a>
                    <span className="text-[11px] font-mono text-[var(--muted)] inline-flex items-center gap-1 shrink-0">
                      <Star className="w-3 h-3 text-[var(--warning)]" />
                      {repo.stars}
                    </span>
                  </div>
                  <p className="text-xs text-[var(--muted)]">{repo.description}</p>
                  <Button
                    variant="outline"
                    size="sm"
                    className="w-full"
                    icon={<Download className="w-3.5 h-3.5" />}
                    onClick={() =>
                      onToast('Downloading GitHub repo', `Fetching ${repo.name}@main.zip`)
                    }
                  >
                    Download repo ZIP
                  </Button>
                </div>
              ))}
            </div>
          </div>
        </div>

        {/* Code Editor / Fallback / OCR Beta */}
        <div className="lg:col-span-8 space-y-4">
          {selectedItem.code ? (
            <div className="tn-card p-4 space-y-3">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div className="flex items-center gap-2 min-w-0">
                  <FileCode className="w-4 h-4 text-[var(--accent)] shrink-0" />
                  <span className="text-sm font-semibold truncate">{selectedItem.videoTitle}</span>
                  {selectedItem.source && (
                    <StatusBadge tone="cyan">{selectedItem.source}</StatusBadge>
                  )}
                </div>
                <Button
                  size="sm"
                  variant="outline"
                  icon={<Download className="w-3.5 h-3.5" />}
                  onClick={() =>
                    onToast('File saved', `Downloaded ${selectedItem.fileName} to ~/NexTube/Code/`)
                  }
                >
                  Download file
                </Button>
              </div>

              <CodeBlock
                code={displayedCode}
                fileName={selectedItem.fileName}
                language={selectedItem.language}
                onCopy={() => onToast('Code copied', selectedItem.fileName)}
              />
            </div>
          ) : (
            <div className="space-y-4">
              {/* No Code Found Fallback */}
              <div className="tn-card p-6 space-y-3">
                <div className="flex items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <Code2 className="w-4 h-4 text-[var(--muted)]" />
                    <h3 className="text-sm font-semibold">No code found in description or comments</h3>
                  </div>
                  <Button
                    variant="outline"
                    size="sm"
                    onClick={() => setShowDescriptionFallback((v) => !v)}
                  >
                    {showDescriptionFallback ? 'Hide description' : 'View description'}
                  </Button>
                </div>
                <p className="text-xs text-[var(--muted)]">
                  The creator didn&apos;t paste snippets in text for{' '}
                  <span className="text-[var(--text)] font-medium">{selectedItem.videoTitle}</span>.
                </p>
                {showDescriptionFallback && (
                  <div className="p-3.5 rounded-lg bg-[var(--bg)] border border-[var(--border)] text-xs font-mono text-[var(--text)] leading-relaxed">
                    {selectedItem.descriptionFallback}
                  </div>
                )}
              </div>

              {/* Beta OCR Card */}
              <div className="rounded-xl border-2 border-dashed border-[var(--secondary)]/50 bg-[var(--secondary)]/8 p-6 flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4">
                <div className="flex items-start gap-3">
                  <div className="w-10 h-10 rounded-xl bg-[var(--secondary)]/20 border border-[var(--secondary)]/40 flex items-center justify-center text-[var(--secondary)] shrink-0">
                    <ScanText className="w-5 h-5" />
                  </div>
                  <div>
                    <div className="flex items-center gap-2">
                      <h3 className="text-sm font-semibold text-[var(--text)]">
                        Find code on screen (OCR)
                      </h3>
                      <StatusBadge tone="violet">Beta</StatusBadge>
                    </div>
                    <p className="text-xs text-[var(--muted)] mt-1 max-w-lg">
                      Sample video keyframes every 5 seconds and run syntax-aware OCR to reconstruct
                      IDE code shown on screen.
                    </p>
                  </div>
                </div>
                <Button
                  variant="secondary"
                  onClick={() =>
                    onToast('OCR scan queued (Beta)', 'Sampling keyframes from 05. Multithreading...')
                  }
                >
                  Run OCR Scan
                </Button>
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
