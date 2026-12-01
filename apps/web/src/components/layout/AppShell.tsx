import React, { useState } from 'react';
import {
  Bell,
  Clock,
  Code2,
  Download,
  FileText,
  FolderOpen,
  History,
  Layers,
  LayoutDashboard,
  Link2,
  ListOrdered,
  Moon,
  Palette,
  RefreshCw,
  Settings,
  Sparkles,
  Sun,
} from 'lucide-react';
import { detectYoutubeUrlType, THUMBNAILS } from '../../data/mockData';
import { NavRoute, ThemeMode } from '../../types/nextube';
import { Logo } from '../ui/Logo';
import { StatusBadge } from '../ui/Primitives';

interface AppShellProps {
  activeRoute: NavRoute;
  onNavigate: (route: NavRoute) => void;
  theme: ThemeMode;
  onToggleTheme: () => void;
  globalUrl: string;
  onGlobalUrlChange: (url: string) => void;
  onSubmitGlobalUrl: (url: string, target?: NavRoute) => void;
  queueBadgeCount: number;
  onOpenAuth: () => void;
  children: React.ReactNode;
}

interface NavItem {
  id: NavRoute;
  label: string;
  icon: React.ComponentType<{ className?: string }>;
  badge?: number;
}

export const AppShell: React.FC<AppShellProps> = ({
  activeRoute,
  onNavigate,
  theme,
  onToggleTheme,
  globalUrl,
  onGlobalUrlChange,
  onSubmitGlobalUrl,
  queueBadgeCount,
  onOpenAuth,
  children,
}) => {
  const [notifOpen, setNotifOpen] = useState(false);

  const navItems: NavItem[] = [
    { id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard },
    { id: 'download', label: 'Download', icon: Download },
    { id: 'transcripts', label: 'Transcripts', icon: FileText },
    { id: 'code-extractor', label: 'Code Extractor', icon: Code2 },
    { id: 'convert', label: 'Convert', icon: RefreshCw },
    { id: 'library', label: 'Library', icon: FolderOpen },
    { id: 'queue', label: 'Queue', icon: ListOrdered, badge: queueBadgeCount },
    { id: 'history', label: 'History', icon: History },
    { id: 'settings', label: 'Settings', icon: Settings },
  ];

  const mobileNavItems: NavItem[] = [
    { id: 'dashboard', label: 'Home', icon: LayoutDashboard },
    { id: 'download', label: 'Download', icon: Download },
    { id: 'code-extractor', label: 'Code', icon: Code2 },
    { id: 'library', label: 'Library', icon: FolderOpen },
    { id: 'queue', label: 'Queue', icon: ListOrdered, badge: queueBadgeCount },
  ];

  const detected = detectYoutubeUrlType(globalUrl);

  return (
    <div className="min-h-screen flex bg-[var(--bg)] text-[var(--text)]">
      {/* Desktop & Tablet Sidebar */}
      <aside className="hidden md:flex flex-col shrink-0 w-[72px] lg:w-64 border-r border-[var(--border)] bg-[var(--surface)] sticky top-0 h-screen z-30 overflow-hidden">
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-x-0 top-0 h-64 opacity-80"
          style={{
            background:
              'radial-gradient(circle at 35% 0%, rgba(var(--accent-rgb), 0.14), transparent 62%)',
          }}
        />
        <div className="relative h-[72px] px-3 lg:px-4 flex items-center justify-center lg:justify-start border-b border-[var(--border)]/80">
          <button
            type="button"
            onClick={() => onNavigate('landing')}
            className="cursor-pointer tn-focus rounded-xl p-1.5 lg:px-2 hover:bg-[var(--elevated)] transition-colors"
            title="Back to Landing Page"
          >
            {/* Icon only on tablet (collapsed rail); icon + wordmark on desktop. */}
            <Logo textClassName="hidden lg:block" />
          </button>
        </div>

        <nav className="relative flex-1 py-4 px-2.5 space-y-1 overflow-y-auto">
          <div className="hidden lg:block px-3 pb-2 text-[10px] font-mono font-semibold uppercase tracking-[0.18em] text-[var(--muted)]/70">
            Workspace
          </div>
          {navItems.map((item) => {
            const Icon = item.icon;
            const active = activeRoute === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => onNavigate(item.id)}
                title={item.label}
                className={`group relative w-full min-h-10 flex items-center justify-center lg:justify-between px-2.5 lg:px-3 py-2 rounded-xl text-sm font-semibold transition-all duration-200 cursor-pointer tn-focus ${
                  active
                    ? 'bg-[var(--accent)]/12 text-[var(--accent)] border border-[var(--accent)]/35 shadow-[0_8px_24px_-14px_rgba(var(--accent-rgb),0.8),inset_0_1px_0_rgba(255,255,255,0.05)]'
                    : 'text-[var(--muted)] hover:text-[var(--text)] hover:bg-[var(--elevated)] border border-transparent'
                }`}
              >
                {active && (
                  <span className="absolute -left-2.5 top-1/2 h-5 w-1 -translate-y-1/2 rounded-r-full bg-[var(--accent-fill)] shadow-[0_0_14px_rgba(var(--accent-rgb),0.85)]" />
                )}
                <span className="flex items-center gap-2.5 min-w-0">
                  <span
                    className={`grid h-7 w-7 place-items-center rounded-lg transition-colors ${
                      active
                        ? 'bg-[var(--accent-fill)] text-[var(--on-accent)] shadow-[0_4px_14px_-6px_rgba(var(--accent-rgb),0.9)]'
                        : 'group-hover:bg-[var(--hover)]'
                    }`}
                  >
                    <Icon className="w-4 h-4 shrink-0" />
                  </span>
                  <span className="hidden lg:inline truncate">{item.label}</span>
                </span>
                {typeof item.badge === 'number' && item.badge > 0 && (
                  <span className="hidden lg:inline-flex items-center justify-center min-w-5 h-5 px-1.5 rounded-full text-[10px] font-mono font-bold bg-[var(--accent-fill)] text-[var(--on-accent)] shadow-[0_4px_12px_-5px_rgba(var(--accent-rgb),0.8)]">
                    {item.badge}
                  </span>
                )}
              </button>
            );
          })}
        </nav>

        {/* Sidebar Footer: Design System & Landing */}
        <div className="relative p-2.5 border-t border-[var(--border)]/80 space-y-1 bg-[var(--bg)]/25">
          <div className="hidden lg:block px-3 pb-1.5 text-[10px] font-mono font-semibold uppercase tracking-[0.18em] text-[var(--muted)]/70">
            More
          </div>
          <button
            type="button"
            onClick={() => onNavigate('design-system')}
            title="Design System"
            className={`w-full flex items-center justify-center lg:justify-start gap-2.5 px-2.5 py-2 rounded-xl text-xs font-semibold transition-colors cursor-pointer ${
              activeRoute === 'design-system'
                ? 'bg-[var(--secondary)]/15 text-[var(--secondary)] border border-[var(--secondary)]/35 shadow-[0_8px_20px_-16px_var(--secondary)]'
                : 'text-[var(--muted)] hover:text-[var(--text)] hover:bg-[var(--elevated)]'
            }`}
          >
            <Palette className="w-4 h-4 shrink-0" />
            <span className="hidden lg:inline">Design System</span>
          </button>
          <button
            type="button"
            onClick={() => onNavigate('landing')}
            title="Landing Page"
            className="w-full flex items-center justify-center lg:justify-start gap-2.5 px-2.5 py-2 rounded-xl text-xs font-semibold text-[var(--muted)] hover:text-[var(--text)] hover:bg-[var(--elevated)] transition-colors cursor-pointer"
          >
            <Layers className="w-4 h-4 shrink-0" />
            <span className="hidden lg:inline">Landing Page</span>
          </button>
        </div>
      </aside>

      {/* Main Column */}
      <div className="flex-1 flex flex-col min-w-0 pb-[calc(5.5rem+env(safe-area-inset-bottom))] md:pb-0">
        {/* Top Bar */}
        <header className="min-h-16 md:min-h-[72px] sticky top-0 z-20 px-3 sm:px-6 py-2 md:py-0 border-b border-[var(--border)]/80 bg-[var(--surface)]/88 backdrop-blur-xl shadow-[0_10px_30px_-28px_rgba(0,0,0,0.9)] flex flex-wrap md:flex-nowrap items-center justify-between gap-2 md:gap-3">
          <div className="order-1 flex items-center gap-2 md:hidden">
            <button
              type="button"
              onClick={() => onNavigate('landing')}
              className="cursor-pointer"
            >
              <Logo compact />
            </button>
          </div>

          {/* Global Paste YouTube Link */}
          <form
            onSubmit={(e) => {
              e.preventDefault();
              onSubmitGlobalUrl(globalUrl, 'download');
            }}
            className="order-3 md:order-none basis-full md:basis-auto flex-1 max-w-2xl flex items-center gap-2"
          >
            <div className="relative flex-1 group">
              <Link2 className="w-4 h-4 text-[var(--muted)] group-focus-within:text-[var(--accent)] absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none transition-colors" />
              <input
                type="text"
                value={globalUrl}
                onChange={(e) => onGlobalUrlChange(e.target.value)}
                placeholder="Paste a YouTube link (video, playlist, or @channel)..."
                className="tn-input w-full pl-9 pr-24 py-2 text-xs sm:text-sm font-mono bg-[var(--bg)]/75 shadow-[inset_0_1px_0_rgba(255,255,255,0.025)]"
              />
              {detected !== 'unknown' && (
                <span className="absolute right-2 top-1/2 -translate-y-1/2">
                  <StatusBadge
                    tone={
                      detected === 'playlist'
                        ? 'cyan'
                        : detected === 'channel'
                          ? 'violet'
                          : 'success'
                    }
                  >
                    {detected.toUpperCase()}
                  </StatusBadge>
                </span>
              )}
            </div>
            <button
              type="submit"
              className="hidden sm:inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg text-xs font-bold bg-[var(--accent-fill)] text-[var(--on-accent)] hover:brightness-110 hover:-translate-y-px transition-all cursor-pointer shrink-0 shadow-[0_8px_18px_-10px_rgba(var(--accent-rgb),0.9)]"
            >
              <Sparkles className="w-3.5 h-3.5" />
              Detect
            </button>
          </form>

          {/* Right Controls: Theme Toggle, Notifications, Avatar */}
          <div className="order-2 md:order-none flex items-center gap-1.5 sm:gap-2 shrink-0 relative">
            <button
              type="button"
              onClick={onToggleTheme}
              aria-label="Toggle theme"
              title={theme === 'dark' ? 'Switch to light theme' : 'Switch to dark theme'}
              className="p-2 rounded-xl border border-[var(--border)] bg-[var(--bg)] text-[var(--muted)] hover:text-[var(--text)] hover:border-[var(--border-strong)] hover:bg-[var(--elevated)] transition-colors cursor-pointer tn-focus"
            >
              {theme === 'dark' ? <Sun className="w-4 h-4" /> : <Moon className="w-4 h-4" />}
            </button>

            <div className="relative">
              <button
                type="button"
                onClick={() => setNotifOpen((v) => !v)}
                aria-label="Notifications"
                className="p-2 rounded-xl border border-[var(--border)] bg-[var(--bg)] text-[var(--muted)] hover:text-[var(--text)] hover:border-[var(--border-strong)] hover:bg-[var(--elevated)] transition-colors cursor-pointer tn-focus relative"
              >
                <Bell className="w-4 h-4" />
                <span className="absolute top-1.5 right-1.5 w-2 h-2 rounded-full bg-[var(--accent-fill)] ring-2 ring-[var(--bg)] shadow-[0_0_8px_rgba(var(--accent-rgb),0.8)]" />
              </button>

              {notifOpen && (
                <div className="absolute right-0 mt-2 w-[calc(100vw-1.5rem)] max-w-80 tn-card p-3 shadow-2xl z-50 space-y-2">
                  <div className="flex items-center justify-between pb-2 border-b border-[var(--border)]">
                    <span className="text-xs font-semibold">Notifications</span>
                    <span className="text-[11px] font-mono text-[var(--accent)]">2 unread</span>
                  </div>
                  <div className="p-2 rounded-lg bg-[var(--bg)] border border-[var(--border)] text-xs space-y-1">
                    <div className="font-medium text-[var(--text)]">
                      NeetCode 150 transcripts cached
                    </div>
                    <div className="text-[var(--muted)] flex items-center gap-1">
                      <Clock className="w-3 h-3" /> 18m ago · 18 Markdown files ready
                    </div>
                  </div>
                  <div className="p-2 rounded-lg bg-[var(--bg)] border border-[var(--border)] text-xs space-y-1">
                    <div className="font-medium text-[var(--error)]">
                      HTTP 403 on Private Member Stream
                    </div>
                    <div className="text-[var(--muted)]">
                      Update yt-dlp or upload cookies.txt in Settings.
                    </div>
                  </div>
                </div>
              )}
            </div>

            <button
              type="button"
              onClick={onOpenAuth}
              title="Account & Sign in"
              className="flex items-center gap-2 pl-1 pr-2 py-1 rounded-xl border border-[var(--border)] bg-[var(--bg)] hover:bg-[var(--elevated)] hover:border-[var(--border-strong)] transition-colors cursor-pointer tn-focus"
            >
              <img
                src={THUMBNAILS.avatar}
                alt="Developer avatar"
                className="w-6 h-6 rounded-md object-cover"
              />
              <span className="hidden lg:inline text-xs font-medium text-[var(--text)]">
                alex.dev
              </span>
            </button>
          </div>
        </header>

        {/* Page Content */}
        <main className="flex-1 p-3 sm:p-6 max-w-[1440px] w-full mx-auto">{children}</main>
      </div>

      {/* Mobile Bottom Tab Bar */}
      <nav className="mobile-safe-bottom md:hidden fixed bottom-2 left-2 right-2 z-30 min-h-16 bg-[var(--surface)]/92 backdrop-blur-xl border border-[var(--border-strong)] rounded-2xl flex items-center justify-around px-1.5 shadow-[0_18px_50px_-14px_rgba(0,0,0,0.75),inset_0_1px_0_rgba(255,255,255,0.05)]">
        {mobileNavItems.map((item) => {
          const Icon = item.icon;
          const active = activeRoute === item.id;
          return (
            <button
              key={item.id}
              type="button"
              onClick={() => onNavigate(item.id)}
              className={`group relative min-w-0 flex-1 flex flex-col items-center justify-center gap-0.5 px-1 py-1.5 rounded-xl text-[10px] font-semibold cursor-pointer transition-colors ${
                active
                  ? 'text-[var(--accent)]'
                  : 'text-[var(--muted)] hover:text-[var(--text)]'
              }`}
            >
              {active && (
                <span className="absolute -top-1 h-1 w-5 rounded-full bg-[var(--accent-fill)] shadow-[0_0_12px_rgba(var(--accent-rgb),0.85)]" />
              )}
              <span
                className={`grid h-7 w-9 place-items-center rounded-lg transition-colors ${
                  active ? 'bg-[var(--accent)]/14' : 'group-hover:bg-[var(--elevated)]'
                }`}
              >
                <Icon className="w-4 h-4" />
              </span>
              <span>{item.label}</span>
              {typeof item.badge === 'number' && item.badge > 0 && (
                <span className="absolute top-0.5 right-1 min-w-4 h-4 px-1 rounded-full text-[9px] font-mono font-bold bg-[var(--accent-fill)] text-[var(--on-accent)] flex items-center justify-center">
                  {item.badge}
                </span>
              )}
            </button>
          );
        })}
      </nav>
    </div>
  );
};
