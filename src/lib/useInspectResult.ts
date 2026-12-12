import { useEffect, useState } from 'react';
import { ApiError, inspect } from './api';
import { InspectResult } from '../types/nextube';

export type InspectState =
  | { status: 'idle' }
  | { status: 'loading' }
  | { status: 'ready'; result: InspectResult }
  | { status: 'error'; message: string };

const INSPECT_DELAY_MS = 500;

/**
 * Reads the link as the person types (after a short pause) and keeps track of which of its videos are
 * ticked. A newly read link starts with every video ticked.
 */
export function useInspectResult(url: string) {
  const [state, setState] = useState<InspectState>({ status: 'idle' });
  const [selectedIds, setSelectedIds] = useState<string[]>([]);

  useEffect(() => {
    const trimmed = url.trim();
    if (!trimmed) {
      setState({ status: 'idle' });
      return;
    }
    const controller = new AbortController();
    setState({ status: 'loading' });
    const timer = setTimeout(() => {
      inspect(trimmed, {}, controller.signal)
        .then((result) => {
          setState({ status: 'ready', result });
          setSelectedIds(result.items.map((v) => v.id));
        })
        .catch((error: unknown) => {
          if (controller.signal.aborted) return;
          setState({
            status: 'error',
            message:
              error instanceof ApiError || error instanceof Error ? error.message : 'Could not read this link.',
          });
        });
    }, INSPECT_DELAY_MS);
    return () => {
      clearTimeout(timer);
      controller.abort();
    };
  }, [url]);

  return { state, selectedIds, setSelectedIds };
}
