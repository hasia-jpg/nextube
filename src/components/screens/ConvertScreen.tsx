import React, { useState } from 'react';
import { ArrowRight, FolderOpen, Play, RefreshCw } from 'lucide-react';
import { LibraryItem } from '../../types/nextube';
import {
  Button,
  Chip,
  DropZone,
  ProgressBar,
  SegmentedControl,
  StatusBadge,
} from '../ui/Primitives';

interface ConvertScreenProps {
  libraryItems: LibraryItem[];
  onToast: (title: string, description?: string) => void;
}

interface ConvertTask {
  id: string;
  sourceName: string;
  targetFormat: string;
  beforeSize: string;
  afterSize: string;
  progress: number;
  status: 'running' | 'completed' | 'queued';
}

export const ConvertScreen: React.FC<ConvertScreenProps> = ({ libraryItems, onToast }) => {
  const [selectedSource, setSelectedSource] = useState('03-oop-inheritance.mp4');
  const [sourceSizeMb, setSourceSizeMb] = useState(342);
  const [targetFormat, setTargetFormat] = useState<'MP3' | 'M4A' | 'MP4' | 'WebM'>('MP3');
  const [bitrate, setBitrate] = useState<'128 kbps' | '192 kbps' | '320 kbps'>('192 kbps');
  const [videoPreset, setVideoPreset] = useState<'High (CRF 18)' | 'Balanced (CRF 23)' | 'Compact (CRF 28)'>('Balanced (CRF 23)');
  const [tasks, setTasks] = useState<ConvertTask[]>([
    {
      id: 'cv-1',
      sourceName: 'lecture-09-bfs.mp4',
      targetFormat: 'MP3 · 192 kbps',
      beforeSize: '510 MB',
      afterSize: '45.8 MB',
      progress: 100,
      status: 'completed',
    },
    {
      id: 'cv-2',
      sourceName: 'ts-generics.mp4',
      targetFormat: 'WebM · VP9',
      beforeSize: '116 MB',
      afterSize: '74.2 MB',
      progress: 64,
      status: 'running',
    },
  ]);

  const isAudioTarget = targetFormat === 'MP3' || targetFormat === 'M4A';
  const estimatedAfterMb = isAudioTarget
    ? Math.max(4, Math.round(sourceSizeMb * (bitrate === '320 kbps' ? 0.14 : bitrate === '192 kbps' ? 0.09 : 0.06)))
    : Math.round(sourceSizeMb * (videoPreset.includes('Compact') ? 0.52 : videoPreset.includes('Balanced') ? 0.72 : 0.94));

  const savingsPct = Math.max(0, Math.round(((sourceSizeMb - estimatedAfterMb) / sourceSizeMb) * 100));

  const handleStartConvert = () => {
    const newTask: ConvertTask = {
      id: `cv-${Date.now().toString().slice(-4)}`,
      sourceName: selectedSource,
      targetFormat: isAudioTarget ? `${targetFormat} · ${bitrate}` : `${targetFormat} · ${videoPreset.split(' ')[0]}`,
      beforeSize: `${sourceSizeMb} MB`,
      afterSize: `${estimatedAfterMb} MB`,
      progress: 18,
      status: 'running',
    };
    setTasks((prev) => [newTask, ...prev]);
    onToast('Conversion started', `${selectedSource} → ${targetFormat}`);
  };

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-xl sm:text-2xl font-bold tracking-tight">Media Converter</h1>
        <p className="text-xs sm:text-sm text-[var(--muted)] mt-0.5">
          Convert media from your Library with cloud FFmpeg and preview before/after file sizes.
        </p>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* Left: Input & Target Options */}
        <div className="lg:col-span-7 space-y-5">
          <div className="tn-card p-5 space-y-4">
            <DropZone
              title="Drop a media file here, or click to load sample"
              subtitle={`Selected: ${selectedSource} (${sourceSizeMb} MB)`}
              acceptLabel="MP4, MKV, WebM, MP3, M4A, WAV"
              onSelectFile={(name) => {
                setSelectedSource(name);
                setSourceSizeMb(342);
                onToast('Loaded file', name);
              }}
            />

            {/* Pick from Library */}
            <div className="space-y-2">
              <div className="flex items-center gap-2 text-xs font-medium text-[var(--muted)]">
                <FolderOpen className="w-3.5 h-3.5" />
                Or pick from your Library
              </div>
              <div className="flex flex-wrap gap-1.5">
                {libraryItems.slice(0, 4).map((item) => {
                  const primaryFile = item.files[0];
                  return (
                    <Chip
                      key={item.id}
                      mono
                      selected={selectedSource === primaryFile.name}
                      onClick={() => {
                        setSelectedSource(primaryFile.name);
                        setSourceSizeMb(item.sizeMb);
                      }}
                    >
                      {primaryFile.name}
                    </Chip>
                  );
                })}
              </div>
            </div>
          </div>

          {/* Target Format & Quality */}
          <div className="tn-card p-5 space-y-5">
            <div className="space-y-2">
              <label className="text-xs font-medium text-[var(--muted)] block">Target Format</label>
              <SegmentedControl
                value={targetFormat}
                onChange={setTargetFormat}
                options={[
                  { label: 'MP3', value: 'MP3' },
                  { label: 'M4A', value: 'M4A' },
                  { label: 'MP4', value: 'MP4' },
                  { label: 'WebM', value: 'WebM' },
                ]}
              />
            </div>

            {isAudioTarget ? (
              <div className="space-y-2">
                <label className="text-xs font-medium text-[var(--muted)] block">
                  Audio Bitrate
                </label>
                <div className="flex flex-wrap gap-2">
                  {(['128 kbps', '192 kbps', '320 kbps'] as const).map((b) => (
                    <Chip key={b} mono selected={bitrate === b} onClick={() => setBitrate(b)}>
                      {b}
                    </Chip>
                  ))}
                </div>
              </div>
            ) : (
              <div className="space-y-2">
                <label className="text-xs font-medium text-[var(--muted)] block">
                  Video Quality Preset
                </label>
                <div className="flex flex-wrap gap-2">
                  {(['High (CRF 18)', 'Balanced (CRF 23)', 'Compact (CRF 28)'] as const).map(
                    (p) => (
                      <Chip
                        key={p}
                        mono
                        selected={videoPreset === p}
                        onClick={() => setVideoPreset(p)}
                      >
                        {p}
                      </Chip>
                    )
                  )}
                </div>
              </div>
            )}

            {/* Before / After Estimate */}
            <div className="p-4 rounded-xl bg-[var(--bg)] border border-[var(--border)] flex flex-col sm:flex-row sm:items-center justify-between gap-4">
              <div className="flex items-center gap-3">
                <div>
                  <div className="text-[11px] font-mono text-[var(--muted)]">BEFORE</div>
                  <div className="text-lg font-mono font-bold">{sourceSizeMb} MB</div>
                </div>
                <ArrowRight className="w-4 h-4 text-[var(--accent)]" />
                <div>
                  <div className="text-[11px] font-mono text-[var(--muted)]">EST. AFTER</div>
                  <div className="text-lg font-mono font-bold text-[var(--success)]">
                    ~{estimatedAfterMb} MB
                  </div>
                </div>
              </div>
              <StatusBadge tone="success">-{savingsPct}% smaller</StatusBadge>
            </div>

            <Button
              size="lg"
              className="w-full"
              icon={<Play className="w-4 h-4" />}
              onClick={handleStartConvert}
            >
              Convert to {targetFormat}
            </Button>
          </div>
        </div>

        {/* Right: Conversion Queue */}
        <div className="lg:col-span-5 tn-card p-5 space-y-4">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <RefreshCw className="w-4 h-4 text-[var(--accent)]" />
              <h2 className="text-base font-semibold">Conversion Queue</h2>
            </div>
            <StatusBadge tone="cyan">{tasks.length} jobs</StatusBadge>
          </div>

          <div className="space-y-3">
            {tasks.map((task) => (
              <div
                key={task.id}
                className="p-3.5 rounded-xl bg-[var(--bg)] border border-[var(--border)] space-y-2.5"
              >
                <div className="flex items-start justify-between gap-2">
                  <div className="min-w-0">
                    <div className="text-xs sm:text-sm font-mono font-medium truncate">
                      {task.sourceName}
                    </div>
                    <div className="text-[11px] font-mono text-[var(--muted)] mt-0.5">
                      {task.targetFormat} · {task.beforeSize} → {task.afterSize}
                    </div>
                  </div>
                  <StatusBadge
                    tone={
                      task.status === 'completed'
                        ? 'success'
                        : task.status === 'running'
                          ? 'cyan'
                          : 'neutral'
                    }
                    dot
                  >
                    {task.status}
                  </StatusBadge>
                </div>
                <div className="flex items-center gap-2.5">
                  <ProgressBar
                    value={task.progress}
                    tone={task.status === 'completed' ? 'success' : 'cyan'}
                    height="sm"
                  />
                  <span className="text-[11px] font-mono text-[var(--muted)] w-9 text-right">
                    {task.progress}%
                  </span>
                </div>
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
};
