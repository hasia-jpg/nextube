import React, { useState } from 'react';
import { CaptionsOff, FolderOpen } from 'lucide-react';
import { ThemeMode } from '../../types/nextube';
import { Logo } from '../ui/Logo';
import {
  Banner,
  Button,
  Chip,
  EmptyState,
  ProgressBar,
  SegmentedControl,
  SkeletonCard,
  StatusBadge,
  Toggle,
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

  // Mirrors the values in src/index.css (dark :root / light [data-theme='light']).
  const themeTokens = [
    { name: 'Background', varName: '--bg', dark: '#12100D', light: '#F7F1E8' },
    { name: 'Surface', varName: '--surface', dark: '#1A1612', light: '#FFFCF7' },
    { name: 'Elevated', varName: '--elevated', dark: '#231E18', light: '#F1E8DB' },
    { name: 'Border', varName: '--border', dark: '#3A3128', light: '#E3D6C3' },
    { name: 'Text Primary', varName: '--text', dark: '#F2E8DA', light: '#2A2118' },
    { name: 'Muted', varName: '--muted', dark: '#A8998A', light: '#6E5F4E' },
    { name: 'Lamp Amber (text)', varName: '--accent', dark: '#E8A94A', light: '#844C0D' },
    { name: 'Lamp Amber (fill)', varName: '--accent-fill', dark: '#E8A94A', light: '#E8A94A' },
    { name: 'Sage Stone', varName: '--secondary', dark: '#9DBFB8', light: '#376159' },
    { name: 'Success', varName: '--success', dark: '#9CCC8F', light: '#326630' },
    { name: 'Warning', varName: '--warning', dark: '#F0904F', light: '#974217' },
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
          <Button variant="danger">Danger</Button>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-3 gap-4 pt-3 border-t border-[var(--border)]">
          <div className="space-y-2">
            <div className="text-xs text-[var(--muted)]">Segmented Control</div>
            <SegmentedControl
              label="Example"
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
          <ProgressBar label="Example" value={72} tone="cyan" />
          <ProgressBar label="Example" value={100} tone="success" />
          <ProgressBar label="Example" value={45} tone="warning" />
        </div>
      </section>

      {/* States: Banners, Empty, Skeletons */}
      <section className="tn-card p-5 space-y-4">
        <h2 className="text-sm font-mono uppercase tracking-wider text-[var(--accent)]">
          04. System States (Banners, Empty, Skeletons)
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
    </div>
  );
};
