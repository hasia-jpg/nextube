import React, { useEffect, useState } from 'react';
import { Archive, Download, RefreshCw } from 'lucide-react';
import { listJobFiles, serverUrl } from '../../lib/api';
import { formatBytes } from '../../lib/format';
import type { JobFilesDto } from '../../lib/jobs';

/** Download links last ten minutes on the server; refresh a little before that. */
const REFRESH_MS = 8 * 60 * 1000;

type LoadState =
  | { status: 'loading' }
  | { status: 'ready'; data: JobFilesDto }
  | { status: 'error'; message: string };

interface JobFilesPanelProps {
  jobId: string;
}

/** The finished files of one job, with a download link for each and one for all of them as a ZIP. */
export const JobFilesPanel: React.FC<JobFilesPanelProps> = ({ jobId }) => {
  const [state, setState] = useState<LoadState>({ status: 'loading' });
  const [reloadCount, setReloadCount] = useState(0);

  useEffect(() => {
    let cancelled = false;
    listJobFiles(jobId)
      .then((data) => {
        if (!cancelled) setState({ status: 'ready', data });
      })
      .catch((error: unknown) => {
        if (cancelled) return;
        setState({
          status: 'error',
          message: error instanceof Error ? error.message : 'Could not load the files.',
        });
      });
    // The links expire, so get fresh ones while the panel stays open.
    const timer = setInterval(() => setReloadCount((n) => n + 1), REFRESH_MS);
    return () => {
      cancelled = true;
      clearInterval(timer);
    };
  }, [jobId, reloadCount]);

  return (
    <div className="mt-2 p-3 rounded-xl border border-[var(--border)] bg-[var(--bg)] space-y-2">
      {state.status === 'loading' && (
        <p className="text-xs text-[var(--muted)]">Loading files…</p>
      )}

      {state.status === 'error' && (
        <div className="flex items-center justify-between gap-3 text-xs">
          <span className="text-[var(--error)]">{state.message}</span>
          <button
            type="button"
            onClick={() => {
              setState({ status: 'loading' });
              setReloadCount((n) => n + 1);
            }}
            className="inline-flex items-center gap-1 text-[var(--accent)] hover:underline cursor-pointer"
          >
            <RefreshCw className="w-3 h-3" /> Try again
          </button>
        </div>
      )}

      {state.status === 'ready' && state.data.files.length === 0 && (
        <p className="text-xs text-[var(--muted)]">
          No files. Nothing was saved, or they were already removed.
        </p>
      )}

      {state.status === 'ready' && state.data.files.length > 0 && (
        <>
          <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
            <span className="font-mono text-[var(--muted)]">
              {state.data.files.length} {state.data.files.length === 1 ? 'file' : 'files'} ·{' '}
              {formatBytes(state.data.totalSize)}
            </span>
            {state.data.zipUrl && state.data.files.length > 1 && (
              <a
                href={serverUrl(state.data.zipUrl)}
                className="inline-flex items-center gap-1.5 font-medium text-[var(--accent)] hover:underline"
              >
                <Archive className="w-3.5 h-3.5" /> Download all as ZIP
              </a>
            )}
          </div>
          <ul className="divide-y divide-[var(--border)] max-h-64 overflow-y-auto">
            {state.data.files.map((file) => (
              <li key={file.path} className="flex items-center justify-between gap-3 py-1.5 text-xs">
                <span className="min-w-0 truncate" title={file.path}>
                  {file.name}
                </span>
                <span className="flex items-center gap-3 shrink-0">
                  <span className="font-mono text-[var(--muted)]">{formatBytes(file.size)}</span>
                  <a
                    href={serverUrl(file.url)}
                    className="inline-flex items-center gap-1 font-medium text-[var(--accent)] hover:underline"
                  >
                    <Download className="w-3.5 h-3.5" /> Download
                  </a>
                </span>
              </li>
            ))}
          </ul>
          <p className="text-[11px] text-[var(--muted)]">
            Files are deleted automatically after a day. Download what you want to keep.
          </p>
        </>
      )}
    </div>
  );
};
