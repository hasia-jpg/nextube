import { useEffect, useState } from 'react';
import { getSystemStatus, SystemStatus } from './api';

export type SystemStatusState =
  | { phase: 'loading' }
  | { phase: 'ready'; status: SystemStatus }
  | { phase: 'unreachable' };

/** Loads the server's tool status (yt-dlp, ffmpeg, Deno) once when a screen opens. */
export function useSystemStatus(): SystemStatusState {
  const [state, setState] = useState<SystemStatusState>({ phase: 'loading' });
  useEffect(() => {
    let cancelled = false;
    getSystemStatus()
      .then((status) => {
        if (!cancelled) setState({ phase: 'ready', status });
      })
      .catch(() => {
        if (!cancelled) setState({ phase: 'unreachable' });
      });
    return () => {
      cancelled = true;
    };
  }, []);
  return state;
}
