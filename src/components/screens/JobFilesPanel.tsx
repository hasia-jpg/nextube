import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Archive, Check, ChevronDown, ChevronUp, Copy, Download, Eye, RefreshCw, Search, X } from 'lucide-react';
import { listJobFiles, serverUrl } from '../../lib/api';
import { formatBytes } from '../../lib/format';
import type { JobFileDto, JobFilesDto } from '../../lib/jobs';
import {
  fetchPreview,
  findMatches,
  isPreviewable,
  MAX_MATCHES,
  PREVIEW_LIMIT_BYTES,
  splitByMatches,
} from '../../lib/preview';
import { LiveStatus } from '../ui/Primitives';

/** Download links last ten minutes on the server; refresh a little before that. */
const REFRESH_MS = 8 * 60 * 1000;

type LoadState =
  | { status: 'loading' }
  | { status: 'ready'; data: JobFilesDto }
  | { status: 'error'; message: string };

type PreviewState =
  | { status: 'loading'; file: JobFileDto }
  | { status: 'ready'; file: JobFileDto; text: string; truncated: boolean }
  | { status: 'error'; file: JobFileDto; message: string };

interface JobFilesPanelProps {
  jobId: string;
}

/** The finished files of one job, with a download link for each and one for all of them as a ZIP. */
export const JobFilesPanel: React.FC<JobFilesPanelProps> = ({ jobId }) => {
  const [state, setState] = useState<LoadState>({ status: 'loading' });
  const [reloadCount, setReloadCount] = useState(0);
  const [preview, setPreview] = useState<PreviewState | null>(null);
  const [copied, setCopied] = useState(false);
  const previewAbort = useRef<AbortController | null>(null);
  const opener = useRef<HTMLElement | null>(null);
  const [query, setQuery] = useState('');
  const [current, setCurrent] = useState(0);
  const activeMark = useRef<HTMLElement | null>(null);

  const previewText = preview?.status === 'ready' ? preview.text : '';
  const matches = useMemo(() => findMatches(previewText, query), [previewText, query]);
  const segments = useMemo(
    () => (matches.length > 0 ? splitByMatches(previewText, matches, query.trim().length) : []),
    [previewText, matches, query],
  );
  const activeIndex = matches.length === 0 ? 0 : Math.min(current, matches.length - 1);

  // keep the match being looked at in view
  useEffect(() => {
    activeMark.current?.scrollIntoView({ block: 'nearest' });
  }, [activeIndex, matches]);

  const stepMatch = (direction: 1 | -1) => {
    if (matches.length === 0) return;
    setCurrent((activeIndex + direction + matches.length) % matches.length);
  };

  // leaving the panel (or opening another file) cancels a read that is still running
  useEffect(() => () => previewAbort.current?.abort(), []);

  const openPreview = (file: JobFileDto) => {
    previewAbort.current?.abort();
    const controller = new AbortController();
    previewAbort.current = controller;
    setCopied(false);
    setQuery('');
    setCurrent(0);
    setPreview({ status: 'loading', file });
    fetchPreview(serverUrl(file.url), file.size, controller.signal)
      .then((result) => {
        if (!controller.signal.aborted) setPreview({ status: 'ready', file, ...result });
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted) return;
        setPreview({
          status: 'error',
          file,
          message: error instanceof Error ? error.message : 'Could not read this file.',
        });
      });
  };

  const closePreview = () => {
    previewAbort.current?.abort();
    setPreview(null);
    opener.current?.focus(); // back to the file's View button
  };

  const copyPreview = async () => {
    if (preview?.status !== 'ready') return;
    try {
      await navigator.clipboard.writeText(preview.text);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch {
      // clipboard blocked: the text can still be selected by hand
    }
  };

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
        <p role="status" className="text-xs text-[var(--muted)]">Loading files…</p>
      )}

      {state.status === 'error' && (
        <div className="flex items-center justify-between gap-3 text-xs">
          <span role="alert" className="text-[var(--error)]">{state.message}</span>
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
                  {isPreviewable(file.name, file.size) && (
                    <button
                      type="button"
                      onClick={(e) => {
                        opener.current = e.currentTarget;
                        openPreview(file);
                      }}
                      aria-label={`View ${file.name}`}
                      className="inline-flex items-center gap-1 font-medium text-[var(--accent)] hover:underline cursor-pointer"
                    >
                      <Eye className="w-3.5 h-3.5" /> View
                    </button>
                  )}
                  <a
                    href={serverUrl(file.url)}
                    aria-label={`Download ${file.name}`}
                    className="inline-flex items-center gap-1 font-medium text-[var(--accent)] hover:underline"
                  >
                    <Download className="w-3.5 h-3.5" /> Download
                  </a>
                </span>
              </li>
            ))}
          </ul>
          {preview && (
            <section
              aria-label={`Preview of ${preview.file.name}`}
              className="rounded-lg border border-[var(--border)] bg-[var(--surface)]"
            >
              <div className="flex items-center justify-between gap-2 px-3 py-2 border-b border-[var(--border)] text-xs">
                <span className="min-w-0 truncate font-medium" title={preview.file.name}>
                  {preview.file.name}
                </span>
                <span className="flex items-center gap-3 shrink-0">
                  {preview.status === 'ready' && (
                    <button
                      type="button"
                      onClick={copyPreview}
                      className="inline-flex items-center gap-1 text-[var(--accent)] hover:underline cursor-pointer"
                    >
                      {copied ? <Check className="w-3.5 h-3.5" /> : <Copy className="w-3.5 h-3.5" />}
                      {copied ? 'Copied' : 'Copy'}
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={closePreview}
                    aria-label="Close preview"
                    className="inline-flex items-center gap-1 text-[var(--muted)] hover:text-[var(--text)] cursor-pointer"
                  >
                    <X className="w-3.5 h-3.5" /> Close
                  </button>
                </span>
              </div>
              <LiveStatus>
                {copied ? 'Copied' : preview.status === 'ready' ? `${preview.file.name} is open below` : ''}
              </LiveStatus>
              <div className="p-3">
                {preview.status === 'loading' && <p className="text-xs text-[var(--muted)]">Reading…</p>}
                {preview.status === 'error' && <p role="alert" className="text-xs text-[var(--error)]">{preview.message}</p>}
                {preview.status === 'ready' && (
                  <>
                    <div className="mb-2 flex flex-wrap items-center gap-2 text-xs">
                      <label htmlFor={`preview-search-${preview.file.path}`} className="sr-only">
                        Search in {preview.file.name}
                      </label>
                      <span className="relative">
                        <Search
                          className="pointer-events-none absolute left-2 top-1/2 -translate-y-1/2 w-3.5 h-3.5 text-[var(--muted)]"
                          aria-hidden="true"
                        />
                        <input
                          id={`preview-search-${preview.file.path}`}
                          type="search"
                          value={query}
                          onChange={(e) => {
                            setQuery(e.target.value);
                            setCurrent(0);
                          }}
                          onKeyDown={(e) => {
                            if (e.key === 'Enter') {
                              e.preventDefault();
                              stepMatch(e.shiftKey ? -1 : 1);
                            }
                          }}
                          placeholder="Search"
                          className="tn-input pl-7 pr-2 py-1 text-xs w-44"
                        />
                      </span>
                      {query.trim() && (
                        <span className="font-mono text-[var(--muted)]" aria-live="polite">
                          {matches.length === 0
                            ? 'No matches'
                            : `${activeIndex + 1} of ${matches.length}${matches.length >= MAX_MATCHES ? '+' : ''}`}
                        </span>
                      )}
                      <button
                        type="button"
                        onClick={() => stepMatch(-1)}
                        disabled={matches.length === 0}
                        aria-label="Previous match"
                        className="p-1.5 rounded text-[var(--muted)] hover:text-[var(--text)] disabled:opacity-40 cursor-pointer disabled:cursor-default"
                      >
                        <ChevronUp className="w-3.5 h-3.5" />
                      </button>
                      <button
                        type="button"
                        onClick={() => stepMatch(1)}
                        disabled={matches.length === 0}
                        aria-label="Next match"
                        className="p-1.5 rounded text-[var(--muted)] hover:text-[var(--text)] disabled:opacity-40 cursor-pointer disabled:cursor-default"
                      >
                        <ChevronDown className="w-3.5 h-3.5" />
                      </button>
                    </div>
                    <pre className="max-h-80 overflow-auto whitespace-pre-wrap break-words text-xs font-mono text-[var(--text)]">
                      {segments.length === 0
                        ? preview.text
                        : segments.map((segment, i) =>
                            segment.match < 0 ? (
                              <React.Fragment key={i}>{segment.text}</React.Fragment>
                            ) : (
                              <mark
                                key={i}
                                ref={segment.match === activeIndex ? activeMark : undefined}
                                className="rounded-sm text-[var(--text)]"
                                style={{
                                  background: `color-mix(in srgb, var(--accent) ${
                                    segment.match === activeIndex ? 45 : 20
                                  }%, transparent)`,
                                }}
                              >
                                {segment.text}
                              </mark>
                            ),
                          )}
                    </pre>
                    {preview.truncated && (
                      <p className="mt-2 text-[11px] text-[var(--muted)]">
                        Showing the first {formatBytes(PREVIEW_LIMIT_BYTES)} of {formatBytes(preview.file.size)}. Download
                        the file to read the rest.
                      </p>
                    )}
                  </>
                )}
              </div>
            </section>
          )}
          <p className="text-[11px] text-[var(--muted)]">
            Files are deleted automatically after a day. Download what you want to keep.
          </p>
        </>
      )}
    </div>
  );
};
