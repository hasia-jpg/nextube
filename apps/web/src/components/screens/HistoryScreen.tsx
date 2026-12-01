import React, { useState } from 'react';
import { RotateCcw, Search } from 'lucide-react';
import { HistoryItem } from '../../types/nextube';
import { Button, Chip, StatusBadge } from '../ui/Primitives';

interface HistoryScreenProps {
  items: HistoryItem[];
  onRerun: (item: HistoryItem) => void;
}

export const HistoryScreen: React.FC<HistoryScreenProps> = ({ items, onRerun }) => {
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState<'all' | 'completed' | 'failed'>('all');

  const filtered = items.filter((i) => {
    if (statusFilter !== 'all' && i.status !== statusFilter) return false;
    if (
      search &&
      !i.title.toLowerCase().includes(search.toLowerCase()) &&
      !i.sourceUrl.toLowerCase().includes(search.toLowerCase())
    ) {
      return false;
    }
    return true;
  });

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl sm:text-2xl font-bold tracking-tight">Job History</h1>
          <p className="text-xs sm:text-sm text-[var(--muted)] mt-0.5">
            Audit past downloads, transcript fetches, code extractions, and conversions.
          </p>
        </div>
        <div className="flex items-center gap-1.5">
          {(['all', 'completed', 'failed'] as const).map((s) => (
            <Chip key={s} selected={statusFilter === s} onClick={() => setStatusFilter(s)}>
              {s.charAt(0).toUpperCase() + s.slice(1)}
            </Chip>
          ))}
        </div>
      </div>

      <div className="tn-card p-3">
        <div className="relative">
          <Search className="w-4 h-4 text-[var(--muted)] absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Filter history by title or YouTube URL..."
            className="tn-input w-full pl-9 pr-3 py-1.5 text-xs sm:text-sm"
          />
        </div>
      </div>

      <div className="tn-card overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full min-w-[700px] text-left border-collapse">
            <thead>
              <tr className="border-b border-[var(--border)] text-[11px] font-mono uppercase text-[var(--muted)] bg-[var(--bg)]/60">
                <th className="py-3 px-4">Job</th>
                <th className="py-3 px-4">Type</th>
                <th className="py-3 px-4">Status</th>
                <th className="py-3 px-4">Date</th>
                <th className="py-3 px-4">Source</th>
                <th className="py-3 px-4 text-right">Action</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--border)] text-sm">
              {filtered.map((item) => (
                <tr key={item.id} className="hover:bg-[var(--elevated)]/40 transition-colors">
                  <td className="py-3.5 px-4">
                    <div className="font-medium text-xs sm:text-sm">{item.title}</div>
                    <div className="text-[11px] font-mono text-[var(--muted)] mt-0.5">
                      {item.details}
                    </div>
                  </td>
                  <td className="py-3.5 px-4">
                    <StatusBadge tone="cyan">{item.action}</StatusBadge>
                  </td>
                  <td className="py-3.5 px-4">
                    <StatusBadge tone={item.status === 'completed' ? 'success' : 'error'} dot>
                      {item.status}
                    </StatusBadge>
                  </td>
                  <td className="py-3.5 px-4 font-mono text-xs text-[var(--muted)] whitespace-nowrap">
                    {item.date}
                  </td>
                  <td className="py-3.5 px-4 font-mono text-xs text-[var(--accent)] max-w-[200px] truncate">
                    {item.sourceUrl}
                  </td>
                  <td className="py-3.5 px-4 text-right">
                    <Button
                      variant="outline"
                      size="sm"
                      icon={<RotateCcw className="w-3.5 h-3.5" />}
                      onClick={() => onRerun(item)}
                    >
                      Re-run
                    </Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
};
