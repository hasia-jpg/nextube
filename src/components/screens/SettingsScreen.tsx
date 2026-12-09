import React, { useEffect, useRef, useState } from 'react';
import {
  CheckCircle2,
  Cookie,
  Shield,
  Trash2,
  Upload,
  Wrench,
} from 'lucide-react';
import { ThemeMode } from '../../types/nextube';
import { useSystemStatus } from '../../lib/useSystemStatus';
import {
  ApiError,
  CookiesStatus,
  deleteCookies,
  getCookiesStatus,
  MAX_COOKIES_BYTES,
  uploadCookies,
} from '../../lib/api';
import { timeLeft } from '../../lib/format';
import {
  Button,
  Chip,
  SegmentedControl,
  StatusBadge,
  Toggle,
} from '../ui/Primitives';

interface SettingsScreenProps {
  theme: ThemeMode;
  onToggleTheme: () => void;
  onToast: (title: string, description?: string) => void;
}

export const SettingsScreen: React.FC<SettingsScreenProps> = ({
  theme,
  onToggleTheme,
  onToast,
}) => {
  const [defaultQuality, setDefaultQuality] = useState<'Best' | '1080p' | '720p'>('1080p');
  const [prefLangs, setPrefLangs] = useState<string[]>(['en', 'en-US']);
  const [cookies, setCookies] = useState<CookiesStatus | null>(null);
  const [cookiesBusy, setCookiesBusy] = useState(false);
  const [cookiesUnknown, setCookiesUnknown] = useState(false);
  const cookieInput = useRef<HTMLInputElement>(null);
  const [proxyUrl, setProxyUrl] = useState('');
  const [notifyDone, setNotifyDone] = useState(true);
  const [notifyErrors, setNotifyErrors] = useState(true);
  const system = useSystemStatus();

  useEffect(() => {
    let cancelled = false;
    getCookiesStatus()
      .then((status) => {
        if (!cancelled) setCookies(status);
      })
      .catch(() => {
        if (!cancelled) setCookiesUnknown(true);
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const failureText = (error: unknown) => (error instanceof ApiError ? error.message : 'Something went wrong.');

  const handleCookieFile = async (file: File | undefined) => {
    if (!file) return;
    if (file.size > MAX_COOKIES_BYTES) {
      onToast('File too large', `A cookies.txt is normally well under ${MAX_COOKIES_BYTES / 1024} KB.`);
      return;
    }
    setCookiesBusy(true);
    try {
      const status = await uploadCookies(await file.text());
      setCookies(status);
      setCookiesUnknown(false);
      const dropped = status.ignored ? ` ${status.ignored} other line(s) were left out.` : '';
      onToast('cookies.txt saved', `${status.count} YouTube/Google cookies kept.${dropped}`);
    } catch (error) {
      onToast('Could not use that file', failureText(error));
    } finally {
      setCookiesBusy(false);
    }
  };

  const handleCookieDelete = async () => {
    setCookiesBusy(true);
    try {
      await deleteCookies();
      setCookies({ present: false, count: null, savedAt: null, expiresAt: null, ignored: null });
      onToast('Cookies deleted', 'Your cookies.txt was removed from the server');
    } catch (error) {
      onToast('Could not delete the cookies', failureText(error));
    } finally {
      setCookiesBusy(false);
    }
  };

  const cookiesPresent = cookies?.present === true;

  return (
    <div className="space-y-6 max-w-4xl">
      <div>
        <h1 className="text-xl sm:text-2xl font-bold tracking-tight">Settings</h1>
        <p className="text-xs sm:text-sm text-[var(--muted)] mt-0.5">
          Set your defaults, manage cookies and notifications, and check service status.
        </p>
      </div>

      {/* Appearance */}
      <div className="tn-card p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <div className="text-sm font-semibold">Appearance</div>
          <div className="text-xs text-[var(--muted)]">
            No account needed. Your theme is kept in this browser only.
          </div>
        </div>
        <SegmentedControl
          size="sm"
          value={theme}
          onChange={() => onToggleTheme()}
          options={[
            { label: 'Dark', value: 'dark' },
            { label: 'Light', value: 'light' },
          ]}
        />
      </div>

      {/* Default Output & Quality */}
      <div className="tn-card p-5 space-y-4">
        <h2 className="text-base font-semibold">Defaults &amp; Language</h2>
        <div className="grid grid-cols-1 gap-4">
          <div>
            <label className="text-xs text-[var(--muted)] block mb-1.5">Default Video Quality</label>
            <SegmentedControl
              size="sm"
              value={defaultQuality}
              onChange={setDefaultQuality}
              options={[
                { label: 'Best', value: 'Best' },
                { label: '1080p', value: '1080p' },
                { label: '720p', value: '720p' },
              ]}
            />
          </div>
        </div>
        <div>
          <label className="text-xs text-[var(--muted)] block mb-1.5">
            Preferred Subtitle &amp; Transcript Languages
          </label>
          <div className="flex flex-wrap gap-1.5">
            {['en', 'en-US', 'es', 'de', 'fr', 'ja'].map((lang) => (
              <Chip
                key={lang}
                mono
                selected={prefLangs.includes(lang)}
                onClick={() =>
                  setPrefLangs((prev) =>
                    prev.includes(lang) ? prev.filter((l) => l !== lang) : [...prev, lang]
                  )
                }
              >
                {lang}
              </Chip>
            ))}
          </div>
        </div>
      </div>

      {/* Cookies Section */}
      <div className="tn-card p-5 space-y-4">
        <div className="flex items-start justify-between gap-3">
          <div className="flex items-center gap-2">
            <Cookie className="w-4 h-4 text-[var(--warning)]" />
            <h2 className="text-base font-semibold">Cookies Authentication (cookies.txt)</h2>
          </div>
          <StatusBadge tone={cookiesPresent ? 'success' : 'neutral'} dot>
            {cookiesPresent ? 'Loaded' : cookiesUnknown ? 'Unknown' : cookies ? 'None' : 'Checking'}
          </StatusBadge>
        </div>
        <p className="text-xs text-[var(--muted)] leading-relaxed">
          Required only for age-restricted lectures, private playlists, or channel-member streams.
        </p>
        <div className="p-3 rounded-xl bg-[var(--bg)] border border-[var(--border)] flex items-start gap-2.5 text-xs text-[var(--muted)]">
          <Shield className="w-4 h-4 text-[var(--success)] shrink-0 mt-0.5" />
          <span>
            <strong className="text-[var(--text)]">Privacy note:</strong> Only your YouTube and
            Google cookies are kept; everything else in the file is thrown away on upload. They are
            used only for your own downloads, are never logged, and are deleted after 24 hours or
            when you press Delete. Cookies give access to a YouTube account, so consider using a
            secondary account.
          </span>
        </div>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <span className="text-xs font-mono text-[var(--text)]">
            {cookiesPresent
              ? `${cookies?.count ?? 0} cookies saved${
                  cookies?.expiresAt ? ` · expires in ${timeLeft(cookies.expiresAt)}` : ''
                }`
              : cookiesUnknown
                ? 'Could not reach the server'
                : 'No cookies file saved'}
          </span>
          <div className="flex items-center gap-2">
            <input
              ref={cookieInput}
              type="file"
              accept=".txt,text/plain"
              className="hidden"
              onChange={(e) => {
                const file = e.target.files?.[0];
                e.target.value = ''; // so choosing the same file again still triggers
                void handleCookieFile(file);
              }}
            />
            <Button
              variant="outline"
              size="sm"
              disabled={cookiesBusy}
              icon={<Upload className="w-3.5 h-3.5" />}
              onClick={() => cookieInput.current?.click()}
            >
              {cookiesPresent ? 'Replace cookies.txt' : 'Upload cookies.txt'}
            </Button>
            {cookiesPresent && (
              <Button
                variant="danger"
                size="sm"
                disabled={cookiesBusy}
                icon={<Trash2 className="w-3.5 h-3.5" />}
                onClick={() => void handleCookieDelete()}
              >
                Delete cookies
              </Button>
            )}
          </div>
        </div>
      </div>

      {/* Proxy & Notifications */}
      <div className="tn-card p-5 space-y-4">
        <h2 className="text-base font-semibold">Network &amp; Notifications</h2>
        <div>
          <label className="text-xs text-[var(--muted)] block mb-1.5">
            Custom Proxy (optional, advanced)
          </label>
          <input
            type="text"
            value={proxyUrl}
            onChange={(e) => setProxyUrl(e.target.value)}
            placeholder="socks5://user:pass@proxy.example.com:1080"
            className="tn-input w-full px-3 py-2 text-xs sm:text-sm font-mono"
          />
          <p className="text-[11px] text-[var(--muted)] mt-1">
            Your jobs run on our servers. Add a proxy only if YouTube keeps blocking requests;
            credentials are encrypted.
          </p>
        </div>
        <div className="space-y-3 pt-2 border-t border-[var(--border)]">
          <Toggle
            label="Email me when jobs finish"
            checked={notifyDone}
            onChange={setNotifyDone}
          />
          <Toggle
            label="Alert on HTTP 403 / rate-limit errors"
            checked={notifyErrors}
            onChange={setNotifyErrors}
          />
        </div>
      </div>

      {/* Tools Status Panel */}
      <div className="tn-card p-5 space-y-4">
        <div className="flex items-center gap-2">
          <Wrench className="w-4 h-4 text-[var(--accent)]" />
          <h2 className="text-base font-semibold">Service Status</h2>
        </div>
        <p className="text-xs text-[var(--muted)]">
          These tools run on Nextube servers and are kept up to date for you.
        </p>
        {system.phase === 'unreachable' && (
          <p className="text-xs text-[var(--error)]">
            Could not reach the Nextube server, so tool status is unknown.
          </p>
        )}
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
          {(
            [
              ['yt-dlp', system.phase === 'ready' ? system.status.ytDlpReady : null, system.phase === 'ready' ? system.status.ytDlpVersion : null],
              ['ffmpeg', system.phase === 'ready' ? system.status.ffmpegReady : null, system.phase === 'ready' ? system.status.ffmpegVersion : null],
              ['Deno', system.phase === 'ready' ? system.status.denoReady : null, system.phase === 'ready' ? system.status.denoVersion : null],
            ] as const
          ).map(([name, ready, version]) => (
            <div
              key={name}
              className="p-4 rounded-xl bg-[var(--bg)] border border-[var(--border)] flex items-center justify-between gap-3"
            >
              <div>
                <div className="text-sm font-semibold font-mono">{name}</div>
                <div className="text-xs font-mono text-[var(--muted)] flex items-center gap-1 mt-0.5">
                  {ready ? <CheckCircle2 className="w-3.5 h-3.5 text-[var(--success)]" /> : null}
                  {ready ? `v${version}` : '--'}
                </div>
              </div>
              <StatusBadge tone={ready ? 'success' : ready === false ? 'error' : 'neutral'}>
                {ready ? 'Ready' : ready === false ? 'Missing' : 'Checking'}
              </StatusBadge>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};
