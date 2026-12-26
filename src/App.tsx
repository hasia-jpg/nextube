import { lazy, Suspense, useCallback, useEffect, useRef, useState } from 'react';
import { AlertCircle, CheckCircle2, Info, X } from 'lucide-react';
import { AppShell } from './components/layout/AppShell';
import { CodeExtractorScreen } from './components/screens/CodeExtractorScreen';
import { ConvertScreen } from './components/screens/ConvertScreen';
import { DashboardScreen } from './components/screens/DashboardScreen';
import { DownloadScreen } from './components/screens/DownloadScreen';
import { LandingPage } from './components/screens/LandingPage';
import { QueueScreen } from './components/screens/QueueScreen';
import { SettingsScreen } from './components/screens/SettingsScreen';
import { TranscriptsScreen } from './components/screens/TranscriptsScreen';
import { SAMPLE_PLAYLIST_URL } from './data/mockData';
import { createJob, deleteJob, getJob, jobAction, JobAction, listJobs, watchJob } from './lib/api';
import { LiveStatus } from './components/ui/Primitives';
import { applyJobEvent, isTerminal, mapJob, upsertJob } from './lib/jobs';
import { addNotice, Notice, noticeFor, showBrowserNotification } from './lib/notices';
import { focusMain } from './lib/focus';
import { hashForRoute, routeFromHash, titleForRoute } from './lib/routes';
import { BatchSettings, useWaitingList } from './lib/useWaitingList';
import {
  CreateJobPayload,
  NavRoute,
  QueueJob,
  ThemeMode,
  ToastMessage,
} from './types/nextube';

/** The design reference page. Only development builds contain it. */
const DesignSystemScreen = import.meta.env.DEV
  ? lazy(() => import('./components/screens/DesignSystemScreen').then((m) => ({ default: m.DesignSystemScreen })))
  : null;

const currentRoute = () => routeFromHash(window.location.hash, import.meta.env.DEV);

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
  const [route, setRoute] = useState<NavRoute>(currentRoute);
  const [notices, setNotices] = useState<Notice[]>([]);
  const [globalUrl, setGlobalUrl] = useState('');
  const [jobs, setJobs] = useState<QueueJob[]>([]);
  // One live stream per unfinished job; each entry closes its stream.
  const watchers = useRef(new Map<string, () => void>());
  const [toasts, setToasts] = useState<ToastMessage[]>([]);

  useEffect(() => {
    const root = document.documentElement;
    // data-theme drives NexTube tokens; the .dark class drives Tailwind's `dark:` variants.
    root.setAttribute('data-theme', theme);
    root.classList.toggle('dark', theme === 'dark');
    try {
      localStorage.setItem('nextube-theme', theme);
    } catch {
      // Ignore storage failures (private mode).
    }
  }, [theme]);

  /** Opens a screen and puts it in the address, so reload and the Back button work. */
  const navigate = useCallback((next: NavRoute) => {
    if (currentRoute() !== next) {
      window.history.pushState(null, '', hashForRoute(next) || window.location.pathname + window.location.search);
      window.scrollTo(0, 0);
    }
    setRoute(next);
  }, []);

  useEffect(() => {
    const follow = () => setRoute(currentRoute());
    window.addEventListener('popstate', follow);
    window.addEventListener('hashchange', follow);
    return () => {
      window.removeEventListener('popstate', follow);
      window.removeEventListener('hashchange', follow);
    };
  }, []);

  // A new screen: name it in the tab and start reading at its top, not at the menu button that was pressed.
  const shownRoute = useRef(route);
  useEffect(() => {
    document.title = titleForRoute(route);
    if (shownRoute.current === route) return;
    shownRoute.current = route;
    focusMain();
  }, [route]);

  const pushToast = useCallback(
    (title: string, description?: string, variant: ToastMessage['variant'] = 'success') => {
      const id = `${Date.now()}-${Math.random().toString(36).slice(2, 6)}`;
      setToasts((prev) => [...prev, { id, title, description, variant }]);
      if (variant === 'error') return; // stays until it is closed, so there is time to read it
      setTimeout(() => {
        setToasts((prev) => prev.filter((t) => t.id !== id));
      }, 6000);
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
      return job;
    } catch {
      // the live stream or the next list load will catch up
      return null;
    }
  }, []);

  /** Puts a finished or failed job in the bell menu and, when the page is in the background, tells the browser. */
  const announce = useCallback(
    (job: QueueJob) => {
      const notice = noticeFor(job);
      if (!notice) return;
      setNotices((prev) => addNotice(prev, notice));
      if (document.hidden) showBrowserNotification(notice, () => navigate('queue'));
    },
    [navigate]
  );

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
            void refreshJob(id).then((job) => job && announce(job));
          }
        },
        () => stopWatching(id)
      );
      watchers.current.set(id, close);
    },
    [announce, refreshJob, stopWatching]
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
    navigate(target);
    pushToast('YouTube link detected', 'Reading the link…');
  };

  const addJob = async (payload: CreateJobPayload) => {
    const job = mapJob(await createJob(payload));
    setJobs((prev) => upsertJob(prev, job));
    watchJobLive(job.id);
    return job;
  };

  const handleAddToQueue = async (payload: CreateJobPayload) => {
    try {
      const job = await addJob(payload);
      pushToast('Added to Queue', job.title);
      navigate('queue');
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
      focusMain(); // the button that was pressed is gone
      pushToast('Deleted', 'The job and its files were removed.', 'info');
    } catch (error) {
      pushToast('Could not delete the job', errorMessage(error), 'error');
    }
  };

  const activeQueueCount = jobs.filter(
    (j) => j.state === 'running' || j.state === 'queued' || j.state === 'paused'
  ).length;

  const waiting = useWaitingList({
    activeCount: activeQueueCount,
    addJob: async (payload) => {
      await addJob(payload);
    },
    onRefused: (url, reason) => {
      const at = Date.now();
      setNotices((prev) => addNotice(prev, { id: `${url}-${at}`, title: url, detail: reason, failed: true, at, read: false }));
      pushToast('Could not add a link', reason, 'error');
    },
  });

  const handleAddBatch = (urls: string[], settings: BatchSettings) => {
    waiting.add(urls, settings);
    navigate('queue');
  };

  const markNoticesRead = useCallback(() => setNotices((prev) => prev.map((n) => ({ ...n, read: true }))), []);

  const renderScreen = () => {
    switch (route) {
      case 'dashboard':
        return (
          <DashboardScreen
            jobs={jobs}
            onNavigate={navigate}
          />
        );
      case 'download':
        return (
          <DownloadScreen
            url={globalUrl}
            onUrlChange={setGlobalUrl}
            onAddToQueue={handleAddToQueue}
            onAddBatch={handleAddBatch}
          />
        );
      case 'transcripts':
        return (
          <TranscriptsScreen
            url={globalUrl}
            onUrlChange={setGlobalUrl}
            onAddToQueue={handleAddToQueue}
          />
        );
      case 'code-extractor':
        return (
          <CodeExtractorScreen
            url={globalUrl}
            onUrlChange={setGlobalUrl}
            onAddToQueue={handleAddToQueue}
          />
        );
      case 'convert':
        return (
          <ConvertScreen
            jobs={jobs}
            onAddToQueue={handleAddToQueue}
            onUploaded={(job) => setJobs((prev) => upsertJob(prev, job))}
          />
        );
      case 'queue':
        return (
          <QueueScreen
            jobs={jobs}
            onJobAction={handleJobAction}
            onDeleteJob={handleDeleteJob}
            onNavigate={navigate}
            waiting={waiting}
          />
        );
      case 'settings':
        return (
          <SettingsScreen
            theme={theme}
            onToggleTheme={handleToggleTheme}
            onToast={pushToast}
          />
        );
      case 'design-system':
        return DesignSystemScreen ? (
          <Suspense fallback={null}>
            <DesignSystemScreen
              theme={theme}
              onToggleTheme={handleToggleTheme}
              onToast={(t, d) => pushToast(t, d)}
            />
          </Suspense>
        ) : null;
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
          onNavigate={navigate}
        />
      ) : (
        <AppShell
          activeRoute={route}
          onNavigate={navigate}
          notices={notices}
          onNoticesRead={markNoticesRead}
          onClearNotices={() => setNotices([])}
          theme={theme}
          onToggleTheme={handleToggleTheme}
          globalUrl={globalUrl}
          onGlobalUrlChange={setGlobalUrl}
          onSubmitGlobalUrl={handleDetectAndGo}
          queueBadgeCount={activeQueueCount}
        >
          {renderScreen()}
        </AppShell>
      )}

      <LiveStatus>{notices[0] ? `${notices[0].title}: ${notices[0].detail}` : ''}</LiveStatus>

      {/* Toast Stack */}
      <div aria-live="polite" className="fixed bottom-[calc(5.5rem+env(safe-area-inset-bottom))] md:bottom-5 right-4 z-50 flex flex-col gap-2 w-80 max-w-[calc(100vw-2rem)] pointer-events-none">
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
                  <div className="text-[11px] text-[var(--muted)] break-words mt-0.5">
                    {toast.description}
                  </div>
                )}
              </div>
            </div>
            <button
              type="button"
              onClick={() => setToasts((prev) => prev.filter((t) => t.id !== toast.id))}
              aria-label="Dismiss"
              className="p-1.5 -m-1.5 rounded text-[var(--muted)] hover:text-[var(--text)] cursor-pointer"
            >
              <X className="w-3.5 h-3.5" />
            </button>
          </div>
        ))}
      </div>
    </>
  );
}
