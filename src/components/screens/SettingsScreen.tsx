import React, { useState } from 'react';
import {
  CheckCircle2,
  Cookie,
  Shield,
  Trash2,
  Upload,
  User,
  Wrench,
} from 'lucide-react';
import { ThemeMode } from '../../types/nextube';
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
  onOpenAuth: () => void;
  onToast: (title: string, description?: string) => void;
}

export const SettingsScreen: React.FC<SettingsScreenProps> = ({
  theme,
  onToggleTheme,
  onOpenAuth,
  onToast,
}) => {
  const [folderTemplate, setFolderTemplate] = useState('{Channel}/{Playlist}');
  const [defaultQuality, setDefaultQuality] = useState<'Best' | '1080p' | '720p'>('1080p');
  const [prefLangs, setPrefLangs] = useState<string[]>(['en', 'en-US']);
  const [cookiesUploaded, setCookiesUploaded] = useState(true);
  const [cookiesName, setCookiesName] = useState('youtube_cookies.txt (4.2 KB)');
  const [proxyUrl, setProxyUrl] = useState('');
  const [notifyDone, setNotifyDone] = useState(true);
  const [notifyErrors, setNotifyErrors] = useState(true);
  const ytDlpVersion = '2025.02.24';

  return (
    <div className="space-y-6 max-w-4xl">
      <div>
        <h1 className="text-xl sm:text-2xl font-bold tracking-tight">Settings</h1>
        <p className="text-xs sm:text-sm text-[var(--muted)] mt-0.5">
          Set your defaults, manage cookies and notifications, and check service status.
        </p>
      </div>

      {/* Account & Theme */}
      <div className="tn-card p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <div className="w-10 h-10 rounded-xl bg-[var(--elevated)] border border-[var(--border)] flex items-center justify-center text-[var(--accent)]">
            <User className="w-5 h-5" />
          </div>
          <div>
            <div className="text-sm font-semibold">alex.dev</div>
            <div className="text-xs text-[var(--muted)]">Learner account · Preferences saved to your account</div>
          </div>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <SegmentedControl
            size="sm"
            value={theme}
            onChange={() => onToggleTheme()}
            options={[
              { label: 'Dark', value: 'dark' },
              { label: 'Light', value: 'light' },
            ]}
          />
          <Button variant="outline" size="sm" onClick={onOpenAuth}>
            Account &amp; Onboarding
          </Button>
        </div>
      </div>

      {/* Default Output & Quality */}
      <div className="tn-card p-5 space-y-4">
        <h2 className="text-base font-semibold">Library Layout &amp; Language</h2>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <div>
            <label className="text-xs text-[var(--muted)] block mb-1.5">Library Folder Layout</label>
            <input
              type="text"
              value={folderTemplate}
              onChange={(e) => setFolderTemplate(e.target.value)}
              className="tn-input w-full px-3 py-2 text-xs sm:text-sm font-mono"
            />
            <p className="text-[11px] text-[var(--muted)] mt-1">
              Files are organised in your Library with this pattern.
            </p>
          </div>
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
          <StatusBadge tone={cookiesUploaded ? 'success' : 'neutral'} dot>
            {cookiesUploaded ? 'Loaded' : 'None'}
          </StatusBadge>
        </div>
        <p className="text-xs text-[var(--muted)] leading-relaxed">
          Required only for age-restricted lectures, private playlists, or channel-member streams.
        </p>
        <div className="p-3 rounded-xl bg-[var(--bg)] border border-[var(--border)] flex items-start gap-2.5 text-xs text-[var(--muted)]">
          <Shield className="w-4 h-4 text-[var(--success)] shrink-0 mt-0.5" />
          <span>
            <strong className="text-[var(--text)]">Privacy note:</strong> Your cookies.txt is
            encrypted on our servers, used only to run your own jobs, and never logged. Cookies
            give access to a YouTube account, so consider using a secondary account. You can
            delete the file at any time.
          </span>
        </div>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <span className="text-xs font-mono text-[var(--text)]">
            {cookiesUploaded ? cookiesName : 'No cookies file configured'}
          </span>
          <div className="flex items-center gap-2">
            <Button
              variant="outline"
              size="sm"
              icon={<Upload className="w-3.5 h-3.5" />}
              onClick={() => {
                setCookiesUploaded(true);
                setCookiesName('youtube_cookies.txt (4.2 KB)');
                onToast('cookies.txt uploaded', 'Encrypted and saved to your account');
              }}
            >
              Upload cookies.txt
            </Button>
            {cookiesUploaded && (
              <Button
                variant="danger"
                size="sm"
                icon={<Trash2 className="w-3.5 h-3.5" />}
                onClick={() => {
                  setCookiesUploaded(false);
                  onToast('Cookies deleted', 'Your cookies.txt was removed from our servers');
                }}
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
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <div className="p-4 rounded-xl bg-[var(--bg)] border border-[var(--border)] flex items-center justify-between gap-3">
            <div>
              <div className="text-sm font-semibold font-mono">yt-dlp</div>
              <div className="text-xs font-mono text-[var(--success)] flex items-center gap-1 mt-0.5">
                <CheckCircle2 className="w-3.5 h-3.5" /> v{ytDlpVersion}
              </div>
            </div>
            <StatusBadge tone="success">Up to date</StatusBadge>
          </div>
          <div className="p-4 rounded-xl bg-[var(--bg)] border border-[var(--border)] flex items-center justify-between gap-3">
            <div>
              <div className="text-sm font-semibold font-mono">ffmpeg</div>
              <div className="text-xs font-mono text-[var(--accent)] flex items-center gap-1 mt-0.5">
                <CheckCircle2 className="w-3.5 h-3.5" /> v7.1.0 (libmp3lame, libvpx)
              </div>
            </div>
            <StatusBadge tone="success">Ready</StatusBadge>
          </div>
        </div>
      </div>
    </div>
  );
};
