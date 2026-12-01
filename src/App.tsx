import { useCallback, useEffect, useState } from 'react';
import { CheckCircle2, Info, X } from 'lucide-react';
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
import {
  INITIAL_HISTORY,
  INITIAL_LIBRARY_ITEMS,
  INITIAL_QUEUE_JOBS,
  SAMPLE_PLAYLIST_URL,
} from './data/mockData';
import {
  HistoryItem,
  JobState,
  LibraryItem,
  NavRoute,
  QueueJob,
  ThemeMode,
  ToastMessage,
} from './types/nextube';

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
  const [globalUrl, setGlobalUrl] = useState(SAMPLE_PLAYLIST_URL);
  const [jobs, setJobs] = useState<QueueJob[]>(INITIAL_QUEUE_JOBS);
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

  // Simulate progress on running jobs
  useEffect(() => {
    const timer = setInterval(() => {
      setJobs((prev) =>
        prev.map((job) => {
          if (job.state !== 'running') return job;
          const nextProgress = Math.min(100, job.progress + 3);
          if (nextProgress >= 100) {
            return {
              ...job,
              progress: 100,
              speed: '—',
              eta: 'Done',
              state: 'completed',
              logs: [...job.logs, '[done] Saved to your Library: Bro Code / Java ✓'],
            };
          }
          return { ...job, progress: nextProgress };
        })
      );
    }, 1800);
    return () => clearInterval(timer);
  }, []);

  const handleToggleTheme = () => {
    setTheme((t) => (t === 'dark' ? 'light' : 'dark'));
  };

  const handleDetectAndGo = (url: string, target: NavRoute = 'download') => {
    const resolved = url.trim() || SAMPLE_PLAYLIST_URL;
    setGlobalUrl(resolved);
    setRoute(target);
    pushToast('YouTube link detected', 'Loaded playlist metadata & options');
  };

  const handleAddToQueue = (job: QueueJob) => {
    setJobs((prev) => [job, ...prev]);
    pushToast('Added to Queue', job.title);
    setRoute('queue');
  };

  const handleUpdateJobState = (id: string, nextState: JobState) => {
    setJobs((prev) =>
      prev.map((j) => {
        if (j.id !== id) return j;
        return {
          ...j,
          state: nextState,
          speed: nextState === 'running' ? '13.6 MB/s' : '0 B/s',
          eta: nextState === 'running' ? '00:42' : nextState === 'paused' ? 'Paused' : j.eta,
          logs: [
            ...j.logs,
            nextState === 'running'
              ? '[nextube] Resumed worker stream'
              : '[nextube] Paused by user',
          ],
        };
      })
    );
  };

  const handleCancelJob = (id: string) => {
    setJobs((prev) => prev.filter((j) => j.id !== id));
    pushToast('Removed from queue', undefined, 'info');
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
            onUpdateJobState={handleUpdateJobState}
            onCancelJob={handleCancelJob}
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
