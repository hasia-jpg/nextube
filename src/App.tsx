import { useCallback, useEffect, useRef, useState } from 'react';
import { AlertCircle, CheckCircle2, Info, X } from 'lucide-react';
import { AppShell } from './components/layout/AppShell';
import { AuthModal } from './components/modals/AuthModal';
import { CodeExtractorScreen } from './components/screens/CodeExtractorScreen';
import { ConvertScreen } from './components/screens/ConvertScreen';
import { DashboardScreen } from './components/screens/DashboardScreen';
import { DesignSystemScreen } from './components/screens/DesignSystemScreen';
import { DownloadScreen } from './components/screens/DownloadScreen';
import { HistoryScreen } from './components/screens/HistoryScreen';
import { LandingPage } from './components/screens/LandingPage';
import { LibraryScreen } from './components/screens/LibraryScreen';
import { QueueScreen } from './components/screens/QueueScreen';
import { SettingsScreen } from './components/screens/SettingsScreen';
import { TranscriptsScreen } from './components/screens/TranscriptsScreen';
import { INITIAL_HISTORY, INITIAL_LIBRARY_ITEMS, SAMPLE_PLAYLIST_URL } from './data/mockData';
import { createJob, deleteJob, getJob, jobAction, JobAction, listJobs, watchJob } from './lib/api';
import { applyJobEvent, isTerminal, mapJob, upsertJob } from './lib/jobs';
import {
  CreateJobPayload,
  HistoryItem,
  LibraryItem,
  NavRoute,
  QueueJob,
  ThemeMode,
  ToastMessage,
} from './types/nextube';

function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : String(error);
}

export default function App() {
  const [theme, setTheme] = useState<ThemeMode>(() => {
    try {
      const saved = localStorage.getItem('nextube-theme');
      if (saved === 'light' || saved === 'dark') return saved;
    } catch {
      // Storage unavailable; fall through to system preference.
    }
    return window.matchMedia?.('(prefers-color-scheme: light)').matches ? 'light' : 'dark';
  });
  const [route, setRoute] = useState<NavRoute>('landing');
  const [globalUrl, setGlobalUrl] = useState('');
  const [jobs, setJobs] = useState<QueueJob[]>([]);
  // One live stream per unfinished job; each entry closes its stream.
  const watchers = useRef(new Map<string, () => void>());
  const [libraryItems, setLibraryItems] = useState<LibraryItem[]>(INITIAL_LIBRARY_ITEMS);
  const [history] = useState<HistoryItem[]>(INITIAL_HISTORY);
  const [toasts, setToasts] = useState<ToastMessage[]>([]);
  const [authOpen, setAuthOpen] = useState(false);

  useEffect(() => {
    const root = document.documentElement;
    // data-theme drives NexTube tokens; the .dark class drives shadcn `dark:` variants.
    root.setAttribute('data-theme', theme);
    root.classList.toggle('dark', theme === 'dark');
    try {
      localStorage.setItem('nextube-theme', theme);
    } catch {
      // Ignore storage failures (private mode).
    }
  }, [theme]);

  const pushToast = useCallback(
    (title: string, description?: string, variant: ToastMessage['variant'] = 'success') => {
      const id = `${Date.now()}-${Math.random().toString(36).slice(2, 6)}`;
      setToasts((prev) => [...prev, { id, title, description, variant }]);
      setTimeout(() => {
        setToasts((prev) => prev.filter((t) => t.id !== id));
      }, 3600);
    },
    []
  );

  const stopWatching = useCallback((id: string) => {
    watchers.current.get(id)?.();
    watchers.current.delete(id);
  }, []);

  /** Reads one job again; a failed job's reason and fix only arrive this way. */
  const refreshJob = useCallback(async (id: string) => {
    try {
      const job = mapJob(await getJob(id));
      setJobs((prev) => upsertJob(prev, job));
    } catch {
      // the live stream or the next list load will catch up
    }
  }, []);

  /** Follows a job live until it finishes. Does nothing if it is already followed. */
  const watchJobLive = useCallback(
    (id: string) => {
      if (watchers.current.has(id)) return;
      const close = watchJob(
        id,
        (event) => {
          setJobs((prev) => applyJobEvent(prev, event));
          const finished =
            (event.type === 'snapshot' && isTerminal(event.job.state)) ||
            (event.type === 'state' && isTerminal(event.state));
          if (finished) {
            // The server ends the stream here; close it too, or the browser reconnects forever.
            stopWatching(id);
            void refreshJob(id);
          }
        },
        () => stopWatching(id)
      );
      watchers.current.set(id, close);
    },
    [refreshJob, stopWatching]
  );

  const loadJobs = useCallback(
    async (quiet: boolean) => {
      try {
        const loaded = (await listJobs()).map((dto) => mapJob(dto));
        setJobs(loaded);
        loaded.filter((j) => !isTerminal(j.state)).forEach((j) => watchJobLive(j.id));
      } catch (error) {
        if (!quiet) pushToast('Could not load the queue', errorMessage(error), 'error');
      }
    },
    [pushToast, watchJobLive]
  );

  // Load once at start-up, and again when the person opens a screen that shows jobs.
  useEffect(() => {
    void loadJobs(false);
    const openStreams = watchers.current;
    return () => {
      openStreams.forEach((close) => close());
      openStreams.clear();
    };
  }, [loadJobs]);

  useEffect(() => {
    if (route === 'queue' || route === 'dashboard') void loadJobs(true);
  }, [route, loadJobs]);

  const handleToggleTheme = () => {
    setTheme((t) => (t === 'dark' ? 'light' : 'dark'));
  };

  const handleDetectAndGo = (url: string, target: NavRoute = 'download') => {
    const resolved = url.trim() || SAMPLE_PLAYLIST_URL;
    setGlobalUrl(resolved);
    setRoute(target);
    pushToast('YouTube link detected', 'Reading the link…');
  };

  const handleAddToQueue = async (payload: CreateJobPayload) => {
    try {
      const job = mapJob(await createJob(payload));
      setJobs((prev) => upsertJob(prev, job));
      watchJobLive(job.id);
      pushToast('Added to Queue', job.title);
      setRoute('queue');
    } catch (error) {
      pushToast('Could not add to queue', errorMessage(error), 'error');
    }
  };

  const handleJobAction = async (id: string, action: JobAction) => {
    try {
      const job = mapJob(await jobAction(id, action));
      setJobs((prev) => upsertJob(prev, job));
      // A retried job is no longer finished, so follow it again.
      if (action === 'resume' || action === 'retry') watchJobLive(id);
    } catch (error) {
      pushToast(`Could not ${action} the job`, errorMessage(error), 'error');
    }
  };

  /** Deletes a finished job and its files on the server, then takes it off the list. */
  const handleDeleteJob = async (id: string) => {
    try {
      await deleteJob(id);
      stopWatching(id);
      setJobs((prev) => prev.filter((j) => j.id !== id));
      pushToast('Deleted', 'The job and its files were removed.', 'info');
    } catch (error) {
      pushToast('Could not delete the job', errorMessage(error), 'error');
    }
  };

  const handleDeleteLibraryItems = (ids: string[]) => {
    setLibraryItems((prev) => prev.filter((item) => !ids.includes(item.id)));
    pushToast('Deleted from Library', `${ids.length} item(s) removed`, 'info');
  };

  const handleRerunHistory = (item: HistoryItem) => {
    setGlobalUrl(item.sourceUrl);
    if (item.action === 'Transcript') setRoute('transcripts');
    else if (item.action === 'Code Extract') setRoute('code-extractor');
    else if (item.action === 'Convert') setRoute('convert');
    else setRoute('download');
    pushToast('Loaded from History', item.title);
  };

  const activeQueueCount = jobs.filter(
    (j) => j.state === 'running' || j.state === 'queued' || j.state === 'paused'
  ).length;

  const renderScreen = () => {
    switch (route) {
      case 'dashboard':
        return (
          <DashboardScreen
            jobs={jobs}
            libraryItems={libraryItems}
            onNavigate={setRoute}
          />
        );
      case 'download':
        return (
          <DownloadScreen
            url={globalUrl}
            onUrlChange={setGlobalUrl}
            onAddToQueue={handleAddToQueue}
          />
        );
      case 'transcripts':
        return (
          <TranscriptsScreen
            url={globalUrl}
            onUrlChange={setGlobalUrl}
            onToast={(t, d) => pushToast(t, d)}
          />
        );
      case 'code-extractor':
        return (
          <CodeExtractorScreen
            url={globalUrl}
            onUrlChange={setGlobalUrl}
            onToast={(t, d) => pushToast(t, d)}
          />
        );
      case 'convert':
        return (
          <ConvertScreen
            libraryItems={libraryItems}
            onToast={(t, d) => pushToast(t, d)}
          />
        );
      case 'library':
        return (
          <LibraryScreen
            items={libraryItems}
            onDeleteItems={handleDeleteLibraryItems}
            onNavigate={setRoute}
            onToast={(t, d) => pushToast(t, d)}
          />
        );
      case 'queue':
        return (
          <QueueScreen
            jobs={jobs}
            onJobAction={handleJobAction}
            onDeleteJob={handleDeleteJob}
            onNavigate={setRoute}
          />
        );
      case 'history':
        return <HistoryScreen items={history} onRerun={handleRerunHistory} />;
      case 'settings':
        return (
          <SettingsScreen
            theme={theme}
            onToggleTheme={handleToggleTheme}
            onOpenAuth={() => setAuthOpen(true)}
            onToast={(t, d) => pushToast(t, d)}
          />
        );
      case 'design-system':
        return (
          <DesignSystemScreen
            theme={theme}
            onToggleTheme={handleToggleTheme}
            onToast={(t, d) => pushToast(t, d)}
          />
        );
      default:
        return null;
    }
  };

  return (
    <>
      {route === 'landing' ? (
        <LandingPage
          theme={theme}
          onToggleTheme={handleToggleTheme}
          url={globalUrl}
          onUrlChange={setGlobalUrl}
          onDetectAndGo={(u) => handleDetectAndGo(u, 'download')}
          onNavigate={setRoute}
          onOpenAuth={() => setAuthOpen(true)}
        />
      ) : (
        <AppShell
          activeRoute={route}
          onNavigate={setRoute}
          theme={theme}
          onToggleTheme={handleToggleTheme}
          globalUrl={globalUrl}
          onGlobalUrlChange={setGlobalUrl}
          onSubmitGlobalUrl={handleDetectAndGo}
          queueBadgeCount={activeQueueCount}
          onOpenAuth={() => setAuthOpen(true)}
        >
          {renderScreen()}
        </AppShell>
      )}

      <AuthModal
        open={authOpen}
        onClose={() => setAuthOpen(false)}
        onToast={(t, d) => pushToast(t, d)}
      />

      {/* Toast Stack */}
      <div className="fixed bottom-[calc(5.5rem+env(safe-area-inset-bottom))] md:bottom-5 right-4 z-50 flex flex-col gap-2 w-80 max-w-[calc(100vw-2rem)] pointer-events-none">
        {toasts.map((toast) => (
          <div
            key={toast.id}
            className="pointer-events-auto tn-card p-3 shadow-2xl flex items-start justify-between gap-2.5 border-[var(--accent)]/35"
          >
            <div className="flex items-start gap-2.5 min-w-0">
              {toast.variant === 'info' ? (
                <Info className="w-4 h-4 text-[var(--accent)] shrink-0 mt-0.5" />
              ) : toast.variant === 'error' || toast.variant === 'warning' ? (
                <AlertCircle className="w-4 h-4 text-[var(--error)] shrink-0 mt-0.5" />
              ) : (
                <CheckCircle2 className="w-4 h-4 text-[var(--success)] shrink-0 mt-0.5" />
              )}
              <div className="min-w-0">
                <div className="text-xs font-semibold text-[var(--text)]">{toast.title}</div>
                {toast.description && (
                  <div className="text-[11px] text-[var(--muted)] truncate mt-0.5">
                    {toast.description}
                  </div>
                )}
              </div>
            </div>
            <button
              type="button"
              onClick={() => setToasts((prev) => prev.filter((t) => t.id !== toast.id))}
              className="text-[var(--muted)] hover:text-[var(--text)] cursor-pointer"
            >
              <X className="w-3.5 h-3.5" />
            </button>
          </div>
        ))}
      </div>
    </>
  );
}
