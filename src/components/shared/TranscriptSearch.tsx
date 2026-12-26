import React, { useState } from 'react';
import { Search } from 'lucide-react';
import { searchTranscripts, TranscriptSearchResult } from '../../lib/api';
import { clock, countLabel } from '../../lib/format';
import { Banner, Button } from '../ui/Primitives';

type SearchState =
  | { status: 'idle' }
  | { status: 'loading' }
  | { status: 'ready'; query: string; result: TranscriptSearchResult }
  | { status: 'error'; message: string };

/** Finds a word or phrase in every transcript this browser has made, with a link to the moment it is said. */
export const TranscriptSearch: React.FC = () => {
  const [query, setQuery] = useState('');
  const [state, setState] = useState<SearchState>({ status: 'idle' });

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    const wanted = query.trim();
    if (wanted.length < 2 || state.status === 'loading') return;
    setState({ status: 'loading' });
    try {
      setState({ status: 'ready', query: wanted, result: await searchTranscripts(wanted) });
    } catch (error) {
      setState({ status: 'error', message: error instanceof Error ? error.message : String(error) });
    }
  };

  return (
    <div className="space-y-4">
      <form onSubmit={submit} role="search" className="tn-card p-4 sm:p-5 flex gap-2">
        <div className="relative flex-1">
          <Search
            className="w-4 h-4 text-[var(--muted)] absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none"
            aria-hidden="true"
          />
          <input
            type="search"
            value={query}
            maxLength={100}
            onChange={(e) => setQuery(e.target.value)}
            aria-label="Word or phrase to find in your transcripts"
            placeholder="A word or phrase someone said"
            className="tn-input w-full pl-9 pr-3 py-2.5 text-sm"
          />
        </div>
        <Button type="submit" size="lg" disabled={query.trim().length < 2 || state.status === 'loading'}>
          {state.status === 'loading' ? 'Searching…' : 'Search'}
        </Button>
      </form>

      {/* Only this line is read out; reading every match would take minutes. */}
      <div aria-live="polite">
        {state.status === 'idle' && (
          <p className="text-xs text-[var(--muted)]">
            Searches every transcript you have made in the last day. Select a time to open the video at that moment.
          </p>
        )}
        {state.status === 'ready' && (
          <p className="text-xs text-[var(--muted)]">
            {state.result.searched === 0
              ? 'You have no transcripts yet. Get some first, then search them here.'
              : state.result.videos.length === 0
                ? `“${state.query}” is not in ${
                    state.result.searched === 1 ? 'your transcript' : `any of your ${state.result.searched} transcripts`
                  }.`
                : `Found in ${state.result.videos.length} of ${countLabel(state.result.searched, 'transcript', 'transcripts')}.`}
            {state.result.truncated && ' Only the newest transcripts were searched.'}
          </p>
        )}
      </div>
      <div className="space-y-4">
        {state.status === 'error' && (
          <Banner tone="error" title="Could not search" description={state.message} />
        )}
        {state.status === 'ready' &&
          state.result.videos.map((video) => (
            <article key={video.videoId} className="tn-card p-4 space-y-2">
              <div className="flex items-baseline justify-between gap-3">
                <h2 className="text-sm font-semibold min-w-0 truncate">{video.title}</h2>
                <span className="text-xs text-[var(--muted)] shrink-0">{countLabel(video.total, 'match', 'matches')}</span>
              </div>
              <ul className="space-y-1.5">
                {video.matches.map((match, i) => (
                  <li key={i} className="flex gap-3 text-xs sm:text-sm">
                    <a
                      href={`https://www.youtube.com/watch?v=${video.videoId}&t=${match.seconds}s`}
                      target="_blank"
                      rel="noopener noreferrer"
                      aria-label={`Open the video at ${clock(match.seconds)}`}
                      className="font-mono text-[var(--accent)] hover:underline shrink-0 w-14 tn-focus rounded"
                    >
                      {clock(match.seconds)}
                    </a>
                    <span className="min-w-0 break-words text-[var(--muted)]">
                      {match.before}
                      <mark className="rounded-sm bg-[var(--accent)]/25 text-[var(--text)]">{match.match}</mark>
                      {match.after}
                    </span>
                  </li>
                ))}
              </ul>
              {video.total > video.matches.length && (
                <p className="text-xs text-[var(--muted)]">
                  The first {video.matches.length} are shown. Open the file in the Queue to see the rest.
                </p>
              )}
            </article>
          ))}
      </div>
    </div>
  );
};
