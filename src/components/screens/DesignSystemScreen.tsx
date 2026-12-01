import React, { useState } from 'react';
import { CaptionsOff, FolderOpen, Info } from 'lucide-react';
import { ThemeMode } from '../../types/nextube';
import { Logo } from '../ui/Logo';
import {
  Banner,
  Button,
  Chip,
  CodeBlock,
  DropZone,
  EmptyState,
  Modal,
  ProgressBar,
  SegmentedControl,
  SkeletonCard,
  StatusBadge,
  Toggle,
  Tooltip,
} from '../ui/Primitives';

interface DesignSystemScreenProps {
  theme: ThemeMode;
  onToggleTheme: () => void;
  onToast: (title: string, description?: string) => void;
}

export const DesignSystemScreen: React.FC<DesignSystemScreenProps> = ({
  theme,
  onToggleTheme,
  onToast,
}) => {
  const [toggleOn, setToggleOn] = useState(true);
  const [seg, setSeg] = useState<'MP4' | 'MP3' | 'MD'>('MP4');
  const [langs, setLangs] = useState<string[]>(['en', 'en-US']);
  const [confirmOpen, setConfirmOpen] = useState(false);

  // Mirrors the values in src/index.css (dark :root / light [data-theme='light']).
  const themeTokens = [
    { name: 'Background', varName: '--bg', dark: '#12100D', light: '#F7F1E8' },
    { name: 'Surface', varName: '--surface', dark: '#1A1612', light: '#FFFCF7' },
    { name: 'Elevated', varName: '--elevated', dark: '#231E18', light: '#F1E8DB' },
    { name: 'Border', varName: '--border', dark: '#3A3128', light: '#E3D6C3' },
    { name: 'Text Primary', varName: '--text', dark: '#F2E8DA', light: '#2A2118' },
    { name: 'Muted', varName: '--muted', dark: '#A8998A', light: '#6E5F4E' },
    { name: 'Lamp Amber (text)', varName: '--accent', dark: '#E8A94A', light: '#93560F' },
    { name: 'Lamp Amber (fill)', varName: '--accent-fill', dark: '#E8A94A', light: '#E8A94A' },
    { name: 'Sage Stone', varName: '--secondary', dark: '#9DBFB8', light: '#3F6E66' },
    { name: 'Success', varName: '--success', dark: '#9CCC8F', light: '#3F7A3A' },
    { name: 'Warning', varName: '--warning', dark: '#F0904F', light: '#B4531F' },
    { name: 'Error', varName: '--error', dark: '#EF7A6E', light: '#B42318' },
  ];

  return (
    <div className="space-y-8">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl sm:text-2xl font-bold tracking-tight">
            NexTube Design System
          </h1>
          <p className="text-xs sm:text-sm text-[var(--muted)] mt-0.5">
            Tokens, typography, 8px spacing grid, 12px radius, and interactive component variants.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Button variant="outline" size="sm" onClick={onToggleTheme}>
            Active Theme: {theme.toUpperCase()}
          </Button>
          <Button
            size="sm"
            onClick={() => onToast('Sample Toast', 'Cyan focus ring & 1px border active')}
          >
            Trigger Toast
          </Button>
        </div>
      </div>

      {/* Brand & Logo */}
      <section className="tn-card p-5 space-y-4">
        <h2 className="text-sm font-mono uppercase tracking-wider text-[var(--accent)]">
          01. Brand Mark &amp; Palette
        </h2>
        <div className="flex flex-wrap items-center gap-6 p-4 rounded-xl bg-[var(--bg)] border border-[var(--border)]">
          <Logo />
          <Logo compact />
        </div>
        <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-6 gap-3">
          {themeTokens.map((t) => (
            <div
              key={t.name}
              className="p-2.5 rounded-xl bg-[var(--surface)] border border-[var(--border)] space-y-2"
            >
              <div className="h-10 rounded-lg overflow-hidden border border-[var(--border)] grid grid-cols-2">
                <div style={{ backgroundColor: t.dark }} title={`Dark ${t.dark}`} />
                <div style={{ backgroundColor: t.light }} title={`Light ${t.light}`} />
              </div>
              <div>
                <div className="text-xs font-medium">{t.name}</div>
                <div className="text-[11px] font-mono text-[var(--muted)]">{t.varName}</div>
                <div className="text-[10px] font-mono text-[var(--muted)]">
                  {t.dark} / {t.light}
                </div>
              </div>
            </div>
          ))}
        </div>
      </section>

      {/* Typography & Spacing */}
      <section className="tn-card p-5 space-y-4">
        <h2 className="text-sm font-mono uppercase tracking-wider text-[var(--accent)]">
          02. Typography &amp; 8px Grid
        </h2>
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          <div className="p-4 rounded-xl bg-[var(--bg)] border border-[var(--border)] space-y-2">
            <div className="text-xs font-mono text-[var(--muted)]">
              HERO — GEORGIA · DISPLAY — SPACE GROTESK · UI — MANROPE
            </div>
            <div className="font-serif text-3xl font-bold tracking-[-0.02em]">Download. Learn.</div>
            <div className="font-heading text-2xl font-bold">Page Title (24px / 700)</div>
            <div className="text-base font-semibold">Section Heading (16px / 600)</div>
            <div className="text-sm text-[var(--muted)]">
              Body copy (14px / 400) optimized for dense developer workflows.
            </div>
          </div>
          <div className="p-4 rounded-xl bg-[var(--bg)] border border-[var(--border)] space-y-2 font-mono">
            <div className="text-xs text-[var(--muted)]">MONO FONT — JETBRAINS MONO</div>
            <div className="text-sm text-[var(--accent)]">03-oop-inheritance.mp4</div>
            <div className="text-xs text-[var(--text)]">[02:15] javac VehicleHierarchy.java</div>
            <div className="text-xs text-[var(--success)]">14.8 MB/s · ETA 00:34 · 12px card radius</div>
          </div>
        </div>
      </section>

      {/* Interactive Controls & Badges */}
      <section className="tn-card p-5 space-y-5">
        <h2 className="text-sm font-mono uppercase tracking-wider text-[var(--accent)]">
          03. Controls, Chips &amp; Status Badges
        </h2>
        <div className="flex flex-wrap items-center gap-3">
          <Button variant="primary">Primary Action</Button>
          <Button variant="secondary">Secondary Violet</Button>
          <Button variant="outline">Outline</Button>
          <Button variant="ghost">Ghost</Button>
          <Button variant="danger" onClick={() => setConfirmOpen(true)}>
            Open Confirm Modal
          </Button>
          <Tooltip label="yt-dlp v2025.02 + ffmpeg 7.1">
            <span className="inline-flex items-center gap-1 text-xs text-[var(--muted)] border border-[var(--border)] rounded-lg px-2.5 py-1.5 cursor-help">
              <Info className="w-3.5 h-3.5" /> Hover Tooltip
            </span>
          </Tooltip>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-3 gap-4 pt-3 border-t border-[var(--border)]">
          <div className="space-y-2">
            <div className="text-xs text-[var(--muted)]">Segmented Control</div>
            <SegmentedControl
              value={seg}
              onChange={setSeg}
              options={[
                { label: 'MP4', value: 'MP4' },
                { label: 'MP3', value: 'MP3' },
                { label: 'MD', value: 'MD' },
              ]}
            />
          </div>
          <div className="space-y-2">
            <div className="text-xs text-[var(--muted)]">Language Chips</div>
            <div className="flex flex-wrap gap-1.5">
              {['en', 'en-US', 'es', 'de', 'ja'].map((l) => (
                <Chip
                  key={l}
                  mono
                  selected={langs.includes(l)}
                  onClick={() =>
                    setLangs((p) => (p.includes(l) ? p.filter((x) => x !== l) : [...p, l]))
                  }
                >
                  {l}
                </Chip>
              ))}
            </div>
          </div>
          <div className="space-y-2">
            <div className="text-xs text-[var(--muted)]">Toggle Switch</div>
            <Toggle
              label="Embed chapters & tags"
              checked={toggleOn}
              onChange={setToggleOn}
            />
          </div>
        </div>

        <div className="flex flex-wrap gap-2 pt-3 border-t border-[var(--border)]">
          <StatusBadge tone="cyan" dot>running</StatusBadge>
          <StatusBadge tone="success" dot>completed</StatusBadge>
          <StatusBadge tone="warning" dot>paused / blocked</StatusBadge>
          <StatusBadge tone="error" dot>failed</StatusBadge>
          <StatusBadge tone="violet" dot>age restricted</StatusBadge>
          <StatusBadge tone="neutral" dot>queued</StatusBadge>
        </div>

        <div className="space-y-2 pt-3 border-t border-[var(--border)]">
          <div className="text-xs text-[var(--muted)]">Progress Bars</div>
          <ProgressBar value={72} tone="cyan" />
          <ProgressBar value={100} tone="success" />
          <ProgressBar value={45} tone="warning" />
        </div>
      </section>

      {/* Code Block & Drop Zone */}
      <section className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        <div className="tn-card p-5 space-y-3">
          <h2 className="text-sm font-mono uppercase tracking-wider text-[var(--accent)]">
            04. Code Block (JetBrains Mono)
          </h2>
          <CodeBlock
            fileName="HelloNexTube.java"
            language="Java"
            code={`public class HelloNexTube {\n    public static void main(String[] args) {\n        System.out.println("Learn offline.");\n    }\n}`}
          />
        </div>
        <div className="tn-card p-5 space-y-3">
          <h2 className="text-sm font-mono uppercase tracking-wider text-[var(--accent)]">
            05. Drag-and-Drop Zone
          </h2>
          <DropZone
            title="Drop video or audio file to transcode"
            subtitle="Or click to load a sample lecture"
            acceptLabel="MP4, WebM, MP3, M4A"
            onSelectFile={(f) => onToast('File dropped', f)}
          />
        </div>
      </section>

      {/* States: Banners, Empty, Skeletons */}
      <section className="tn-card p-5 space-y-4">
        <h2 className="text-sm font-mono uppercase tracking-wider text-[var(--accent)]">
          06. System States (Banners, Empty, Skeletons)
        </h2>
        <Banner
          tone="warning"
          title="Blocked by YouTube — retry later"
          description="Rate limit detected on caption endpoint. Exponential backoff active."
        />
        <Banner
          tone="error"
          title="HTTP 403 Forbidden"
          description="YouTube changed something on our side. We'll retry automatically, or try again in a few minutes."
        />
        <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
          <EmptyState
            icon={<CaptionsOff className="w-5 h-5 text-[var(--warning)]" />}
            title="Captions disabled"
            description="No manual or auto captions available for this video."
          />
          <EmptyState
            icon={<FolderOpen className="w-5 h-5" />}
            title="Empty folder"
            description="Download a playlist to populate this study folder."
          />
          <SkeletonCard />
        </div>
      </section>

      <Modal
        open={confirmOpen}
        onClose={() => setConfirmOpen(false)}
        title="Confirm Deletion"
        subtitle="This will permanently remove the MP4 and extracted files from your Library."
      >
        <div className="flex justify-end gap-2 pt-2">
          <Button variant="ghost" onClick={() => setConfirmOpen(false)}>
            Cancel
          </Button>
          <Button
            variant="danger"
            onClick={() => {
              setConfirmOpen(false);
              onToast('Item deleted', 'Removed from your Library');
            }}
          >
            Delete File
          </Button>
        </div>
      </Modal>
    </div>
  );
};
