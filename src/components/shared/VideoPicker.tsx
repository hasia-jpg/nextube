import React from 'react';
import { CheckSquare, ListVideo, Square } from 'lucide-react';
import { InspectResult } from '../../types/nextube';
import { StatusBadge } from '../ui/Primitives';

interface VideoPickerProps {
  items: InspectResult['items'];
  selectedIds: string[];
  onChange: (ids: string[]) => void;
  emptyText?: string;
}

/** A list of the videos in a link, each with a tick box, and a "tick all" switch. */
export const VideoPicker: React.FC<VideoPickerProps> = ({
  items,
  selectedIds,
  onChange,
  emptyText = 'The videos in the link will be listed here.',
}) => {
  const selectedCount = items.filter((v) => selectedIds.includes(v.id)).length;
  const allSelected = items.length > 0 && selectedCount === items.length;

  const toggle = (id: string) =>
    onChange(selectedIds.includes(id) ? selectedIds.filter((x) => x !== id) : [...selectedIds, id]);

  return (
    <div className="tn-card overflow-hidden">
      <div className="p-4 border-b border-[var(--border)] flex items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <ListVideo className="w-4 h-4 text-[var(--accent)]" />
          <h2 className="text-sm font-semibold">Videos</h2>
          <span className="text-xs font-mono text-[var(--muted)]">
            ({selectedCount} of {items.length} ticked)
          </span>
        </div>
        <button
          type="button"
          onClick={() => onChange(allSelected ? [] : items.map((v) => v.id))}
          disabled={items.length === 0}
          className="inline-flex items-center gap-1.5 text-xs text-[var(--muted)] hover:text-[var(--accent)] cursor-pointer disabled:opacity-45 disabled:cursor-not-allowed"
        >
          {allSelected ? (
            <CheckSquare className="w-4 h-4 text-[var(--accent)]" />
          ) : (
            <Square className="w-4 h-4" />
          )}
          {allSelected ? 'Untick all' : 'Tick all'}
        </button>
      </div>
      {items.length === 0 ? (
        <p className="p-6 text-xs text-[var(--muted)]">{emptyText}</p>
      ) : (
        <ul className="max-h-[28rem] overflow-y-auto divide-y divide-[var(--border)]">
          {items.map((video) => {
            const checked = selectedIds.includes(video.id);
            return (
              <li key={video.id}>
                <button
                  type="button"
                  role="checkbox"
                  aria-checked={checked}
                  onClick={() => toggle(video.id)}
                  className="tn-focus-inset w-full flex items-center gap-3 px-4 py-2.5 text-left hover:bg-[var(--elevated)]/50 cursor-pointer"
                >
                  {checked ? (
                    <CheckSquare className="w-4 h-4 text-[var(--accent)] shrink-0" />
                  ) : (
                    <Square className="w-4 h-4 text-[var(--muted)] shrink-0" />
                  )}
                  <span className="w-8 shrink-0 text-xs font-mono text-[var(--muted)]">{video.index}</span>
                  <span className="flex-1 min-w-0 text-xs sm:text-sm truncate">{video.title}</span>
                  {video.hasCaptions === false && <StatusBadge tone="neutral">no captions</StatusBadge>}
                  <span className="shrink-0 text-xs font-mono text-[var(--muted)]">{video.duration}</span>
                </button>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
};
