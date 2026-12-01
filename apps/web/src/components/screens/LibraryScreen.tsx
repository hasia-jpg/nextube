import React, { useMemo, useState } from 'react';
import {
  CheckSquare,
  Folder,
  FolderOpen,
  HardDrive,
  LayoutGrid,
  List,
  RefreshCw,
  RotateCcw,
  Search,
  Square,
  Trash2,
  X,
} from 'lucide-react';
import { LibraryItem, MediaArtifactType, NavRoute } from '../../types/nextube';
import {
  Button,
  Chip,
  EmptyState,
  ProgressBar,
  SegmentedControl,
  StatusBadge,
} from '../ui/Primitives';

interface LibraryScreenProps {
  items: LibraryItem[];
  onDeleteItems: (ids: string[]) => void;
  onNavigate: (route: NavRoute) => void;
  onToast: (title: string, description?: string) => void;
}

export const LibraryScreen: React.FC<LibraryScreenProps> = ({
  items,
  onDeleteItems,
  onNavigate,
  onToast,
}) => {
  const [viewMode, setViewMode] = useState<'grid' | 'list'>('grid');
  const [selectedFolder, setSelectedFolder] = useState<string>('All');
  const [typeFilter, setTypeFilter] = useState<MediaArtifactType | 'All'>('All');
  const [search, setSearch] = useState('');
  const [bulkSelected, setBulkSelected] = useState<string[]>([]);
  const [drawerItem, setDrawerItem] = useState<LibraryItem | null>(null);

  const folders = useMemo(() => {
    const counts = new Map<string, number>();
    items.forEach((i) => counts.set(i.folder, (counts.get(i.folder) || 0) + 1));
    return Array.from(counts.entries());
  }, [items]);

  const filtered = useMemo(() => {
    return items.filter((item) => {
      if (selectedFolder !== 'All' && item.folder !== selectedFolder) return false;
      if (typeFilter !== 'All' && !item.types.includes(typeFilter)) return false;
      if (
        search &&
        !item.title.toLowerCase().includes(search.toLowerCase()) &&
        !item.channel.toLowerCase().includes(search.toLowerCase())
      ) {
        return false;
      }
      return true;
    });
  }, [items, selectedFolder, typeFilter, search]);

  const totalMb = items.reduce((acc, item) => acc + item.sizeMb, 0);
  const totalGb = (totalMb / 1024).toFixed(1);

  const toggleBulk = (id: string, e: React.MouseEvent) => {
    e.stopPropagation();
    setBulkSelected((prev) =>
      prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]
    );
  };

  const chipTone = (t: MediaArtifactType) => {
    switch (t) {
      case 'Video':
        return 'cyan';
      case 'Audio':
        return 'warning';
      case 'Subtitles':
        return 'neutral';
      case 'Transcript':
        return 'success';
      case 'Code':
        return 'violet';
    }
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl sm:text-2xl font-bold tracking-tight">Study Library</h1>
          <p className="text-xs sm:text-sm text-[var(--muted)] mt-0.5">
            Organized by playlist and channel with bundled videos, transcripts, and code.
          </p>
        </div>
        <div className="flex items-center gap-2">
          {bulkSelected.length > 0 && (
            <Button
              variant="danger"
              size="sm"
              icon={<Trash2 className="w-3.5 h-3.5" />}
              onClick={() => {
                onDeleteItems(bulkSelected);
                setBulkSelected([]);
              }}
            >
              Delete ({bulkSelected.length})
            </Button>
          )}
          <SegmentedControl
            size="sm"
            value={viewMode}
            onChange={setViewMode}
            options={[
              { label: 'Grid', value: 'grid', icon: <LayoutGrid className="w-3.5 h-3.5" /> },
              { label: 'List', value: 'list', icon: <List className="w-3.5 h-3.5" /> },
            ]}
          />
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* Folder Tree + Storage Meter */}
        <div className="lg:col-span-3 space-y-4">
          <div className="tn-card p-3 space-y-1">
            <div className="px-2 py-1.5 text-[11px] font-mono uppercase text-[var(--muted)]">
              Folders
            </div>
            <button
              type="button"
              onClick={() => setSelectedFolder('All')}
              className={`w-full flex items-center justify-between px-2.5 py-2 rounded-lg text-xs font-medium cursor-pointer ${
                selectedFolder === 'All'
                  ? 'bg-[var(--accent)]/12 text-[var(--accent)]'
                  : 'text-[var(--muted)] hover:text-[var(--text)] hover:bg-[var(--elevated)]'
              }`}
            >
              <span className="flex items-center gap-2">
                <FolderOpen className="w-3.5 h-3.5" />
                All Folders
              </span>
              <span className="font-mono">{items.length}</span>
            </button>
            {folders.map(([folder, count]) => (
              <button
                key={folder}
                type="button"
                onClick={() => setSelectedFolder(folder)}
                className={`w-full flex items-center justify-between px-2.5 py-2 rounded-lg text-xs font-medium cursor-pointer ${
                  selectedFolder === folder
                    ? 'bg-[var(--accent)]/12 text-[var(--accent)]'
                    : 'text-[var(--muted)] hover:text-[var(--text)] hover:bg-[var(--elevated)]'
                }`}
              >
                <span className="flex items-center gap-2 truncate">
                  <Folder className="w-3.5 h-3.5 shrink-0" />
                  <span className="truncate">{folder}</span>
                </span>
                <span className="font-mono shrink-0">{count}</span>
              </button>
            ))}
          </div>

          {/* Storage Meter */}
          <div className="tn-card p-4 space-y-2.5">
            <div className="flex items-center justify-between text-xs">
              <span className="flex items-center gap-1.5 font-medium">
                <HardDrive className="w-3.5 h-3.5 text-[var(--accent)]" />
                Local Storage
              </span>
              <span className="font-mono text-[var(--muted)]">{totalGb} / 50 GB</span>
            </div>
            <ProgressBar value={Math.min(100, Math.round((totalMb / (50 * 1024)) * 100) + 28)} />
            <p className="text-[11px] text-[var(--muted)]">
              ~/NexTube/ · Auto-cleanup disabled
            </p>
          </div>
        </div>

        {/* Main Items Area */}
        <div className="lg:col-span-9 space-y-4">
          {/* Search & Type Filters */}
          <div className="tn-card p-3 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <div className="relative flex-1">
              <Search className="w-4 h-4 text-[var(--muted)] absolute left-3 top-1/2 -translate-y-1/2" />
              <input
                type="text"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Search library by title or channel..."
                className="tn-input w-full pl-9 pr-3 py-1.5 text-xs sm:text-sm"
              />
            </div>
            <div className="flex flex-wrap items-center gap-1.5">
              {(['All', 'Video', 'Audio', 'Subtitles', 'Transcript', 'Code'] as const).map(
                (t) => (
                  <Chip key={t} selected={typeFilter === t} onClick={() => setTypeFilter(t)}>
                    {t}
                  </Chip>
                )
              )}
            </div>
          </div>

          {filtered.length === 0 ? (
            <EmptyState
              icon={<FolderOpen className="w-6 h-6" />}
              title="No matching library items"
              description="Try clearing your search or folder filter, or download a new playlist."
              action={
                <Button size="sm" onClick={() => onNavigate('download')}>
                  Go to Download
                </Button>
              }
            />
          ) : viewMode === 'grid' ? (
            <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 gap-4">
              {filtered.map((item) => {
                const checked = bulkSelected.includes(item.id);
                return (
                  <div
                    key={item.id}
                    onClick={() => setDrawerItem(item)}
                    className={`tn-card overflow-hidden hover:border-[var(--accent)]/50 transition-all cursor-pointer group ${
                      checked ? 'ring-1 ring-[var(--accent-fill)]' : ''
                    }`}
                  >
                    <div className="relative h-36 overflow-hidden bg-[var(--bg)]">
                      <img
                        src={item.thumbnail}
                        alt={item.title}
                        className="w-full h-full object-cover group-hover:scale-103 transition-transform duration-300"
                      />
                      <button
                        type="button"
                        onClick={(e) => toggleBulk(item.id, e)}
                        className="tn-media-chip absolute top-2.5 left-2.5 p-1 rounded-md hover:text-[var(--accent-fill)] cursor-pointer"
                      >
                        {checked ? (
                          <CheckSquare className="w-4 h-4 text-[var(--accent-fill)]" />
                        ) : (
                          <Square className="w-4 h-4" />
                        )}
                      </button>
                      <span className="tn-media-chip absolute bottom-2 right-2 px-1.5 py-0.5 rounded text-[10px] font-mono">
                        {item.duration}
                      </span>
                    </div>
                    <div className="p-3.5 space-y-2.5">
                      <div>
                        <div className="text-sm font-semibold line-clamp-1">{item.title}</div>
                        <div className="text-[11px] font-mono text-[var(--muted)] mt-0.5">
                          {item.folder} · {item.size} · {item.date}
                        </div>
                      </div>
                      <div className="flex flex-wrap gap-1">
                        {item.types.map((t) => (
                          <StatusBadge key={t} tone={chipTone(t)}>
                            {t}
                          </StatusBadge>
                        ))}
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          ) : (
            <div className="tn-card overflow-hidden divide-y divide-[var(--border)]">
              {filtered.map((item) => {
                const checked = bulkSelected.includes(item.id);
                return (
                  <div
                    key={item.id}
                    onClick={() => setDrawerItem(item)}
                    className="p-3.5 flex items-center justify-between gap-3 hover:bg-[var(--elevated)]/40 cursor-pointer"
                  >
                    <div className="flex items-center gap-3 min-w-0">
                      <button
                        type="button"
                        onClick={(e) => toggleBulk(item.id, e)}
                        className="text-[var(--muted)] hover:text-[var(--accent)] cursor-pointer"
                      >
                        {checked ? (
                          <CheckSquare className="w-4 h-4 text-[var(--accent)]" />
                        ) : (
                          <Square className="w-4 h-4" />
                        )}
                      </button>
                      <img
                        src={item.thumbnail}
                        alt={item.title}
                        className="w-16 h-10 rounded object-cover border border-[var(--border)] shrink-0"
                      />
                      <div className="min-w-0">
                        <div className="text-sm font-medium truncate">{item.title}</div>
                        <div className="text-[11px] font-mono text-[var(--muted)]">
                          {item.folder} · {item.size} · {item.date}
                        </div>
                      </div>
                    </div>
                    <div className="hidden sm:flex items-center gap-1 shrink-0">
                      {item.types.map((t) => (
                        <StatusBadge key={t} tone={chipTone(t)}>
                          {t}
                        </StatusBadge>
                      ))}
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>
      </div>

      {/* Detail Drawer */}
      {drawerItem && (
        <div className="fixed inset-0 z-50 flex justify-end bg-[var(--overlay)] backdrop-blur-xs">
          <div className="w-full max-w-md bg-[var(--surface)] border-l border-[var(--border)] h-full flex flex-col shadow-2xl">
            <div className="px-5 py-4 border-b border-[var(--border)] flex items-center justify-between">
              <span className="text-sm font-semibold">Item Details</span>
              <button
                type="button"
                onClick={() => setDrawerItem(null)}
                className="p-1 rounded-md text-[var(--muted)] hover:text-[var(--text)] cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="p-5 flex-1 overflow-y-auto space-y-5">
              <img
                src={drawerItem.thumbnail}
                alt={drawerItem.title}
                className="w-full h-44 rounded-xl object-cover border border-[var(--border)]"
              />
              <div>
                <h3 className="text-base font-semibold">{drawerItem.title}</h3>
                <p className="text-xs font-mono text-[var(--muted)] mt-1">
                  {drawerItem.folder} · {drawerItem.duration} · {drawerItem.size}
                </p>
              </div>

              <div className="space-y-2">
                <div className="text-xs font-mono uppercase text-[var(--muted)]">
                  Bundled Files ({drawerItem.files.length})
                </div>
                <div className="space-y-1.5">
                  {drawerItem.files.map((f) => (
                    <div
                      key={f.name}
                      className="flex items-center justify-between p-2.5 rounded-lg bg-[var(--bg)] border border-[var(--border)] text-xs"
                    >
                      <span className="font-mono truncate">{f.name}</span>
                      <div className="flex items-center gap-2 shrink-0">
                        <StatusBadge tone={chipTone(f.type)}>{f.type}</StatusBadge>
                        <span className="font-mono text-[var(--muted)]">{f.size}</span>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            </div>
            <div className="p-4 border-t border-[var(--border)] grid grid-cols-3 gap-2">
              <Button
                variant="outline"
                size="sm"
                icon={<RotateCcw className="w-3.5 h-3.5" />}
                onClick={() => {
                  onToast('Re-download queued', drawerItem.title);
                  setDrawerItem(null);
                }}
              >
                Re-dl
              </Button>
              <Button
                variant="outline"
                size="sm"
                icon={<RefreshCw className="w-3.5 h-3.5" />}
                onClick={() => {
                  setDrawerItem(null);
                  onNavigate('convert');
                }}
              >
                Convert
              </Button>
              <Button
                variant="danger"
                size="sm"
                icon={<Trash2 className="w-3.5 h-3.5" />}
                onClick={() => {
                  onDeleteItems([drawerItem.id]);
                  setDrawerItem(null);
                }}
              >
                Delete
              </Button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
