import React, { useEffect, useRef, useState } from 'react';
import {
  ArrowRight,
  Captions,
  CheckCircle2,
  Code2,
  Cpu,
  Download,
  FileCode2,
  FileText,
  HardDrive,
  Link2,
  Menu,
  Moon,
  Palette,
  Pause,
  Play,
  RefreshCw,
  ShieldCheck,
  Sparkles,
  Sun,
  Terminal,
  X,
} from 'lucide-react';
import { detectYoutubeUrlType, SAMPLE_PLAYLIST_URL } from '../../data/mockData';
import { NavRoute, ThemeMode } from '../../types/nextube';
import { SkipLink } from '../layout/SkipLink';
import { Logo } from '../ui/Logo';
import { Button, StatusBadge } from '../ui/Primitives';

interface LandingPageProps {
  theme: ThemeMode;
  onToggleTheme: () => void;
  url: string;
  onUrlChange: (url: string) => void;
  onDetectAndGo: (url: string) => void;
  onNavigate: (route: NavRoute) => void;
}

const JOB_LOG_FRAMES = [
  [
    '▶ Download playlist · 1080p · subtitles: en',
    '› Detected: PLAYLIST (7 videos) · Bro Code — Java 21 Masterclass',
    '› [fetch] Reading metadata, chapters and pinned comments...',
    '› [download] 01-java-setup.mp4 [100%] 184.2 MiB in 11.2s (16.4 MiB/s)',
    '› [transcript] Saved 01-java-setup.md (2,140 words, timestamped)',
    '› [code] Extracted VehicleHierarchy.java from pinned comment ✓',
  ],
  [
    '▶ Extract code · TypeScript · ZIP',
    '› Scanning video description, pinned comment & uploader replies...',
    '› Found 2 TypeScript blocks + GitHub repo: brocode-dev/java-21-course-snippets',
    '› [save] Fireship / TypeScript / generics.ts (3.1 KB)',
    '› [zip] Packaged all snippets -> typescript-generics-code.zip ✓',
  ],
  [
    '▶ Convert · lecture-09.mp4 → MP3 · 192 kbps',
    '› [convert] Audio stream -> MP3 (192 kbps, 48 kHz stereo)',
    '› [estimate] 510 MB (MP4) → 45.8 MB (MP3) — 91% smaller for commute study',
    '› [done] Ready to download: MIT OCW / lecture-09.mp3 ✓',
  ],
];

export const LandingPage: React.FC<LandingPageProps> = ({
  theme,
  onToggleTheme,
  url,
  onUrlChange,
  onDetectAndGo,
  onNavigate,
}) => {
  // The moving parts (typed headline, job log) can be paused, and stay still for people who ask for less motion.
  const [playing, setPlaying] = useState(
    () => !window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
  );
  const [frameIdx, setFrameIdx] = useState(0);
  const [visibleLines, setVisibleLines] = useState(() => (playing ? 1 : JOB_LOG_FRAMES[0].length));

  const heroWords = ['Download.', 'Transcribe.', 'Extract.', 'Learn.'];
  const [wordIdx, setWordIdx] = useState(0);
  const [typedText, setTypedText] = useState('Download.');
  const [isDeleting, setIsDeleting] = useState(false);

  // Top nav: scroll-aware glass state, reading-progress bar, active section, mobile menu.
  const [scrolled, setScrolled] = useState(false);
  const [activeSection, setActiveSection] = useState<string | null>(null);
  const [menuOpen, setMenuOpen] = useState(false);
  const progressRef = useRef<HTMLDivElement>(null);
  const menuButton = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    let frame = 0;
    const update = () => {
      frame = 0;
      const y = window.scrollY;
      setScrolled(y > 12);
      const max = document.documentElement.scrollHeight - window.innerHeight;
      if (progressRef.current) {
        progressRef.current.style.transform = `scaleX(${max > 0 ? Math.min(1, y / max) : 0})`;
      }
    };
    const onScroll = () => {
      if (!frame) frame = requestAnimationFrame(update);
    };
    update();
    window.addEventListener('scroll', onScroll, { passive: true });
    return () => {
      window.removeEventListener('scroll', onScroll);
      if (frame) cancelAnimationFrame(frame);
    };
  }, []);

  useEffect(() => {
    const sections = ['features', 'how-it-works']
      .map((id) => document.getElementById(id))
      .filter((el): el is HTMLElement => Boolean(el));
    const observer = new IntersectionObserver(
      (entries) => {
        entries.forEach((entry) => {
          if (entry.isIntersecting) setActiveSection(entry.target.id);
          else setActiveSection((cur) => (cur === entry.target.id ? null : cur));
        });
      },
      { rootMargin: '-45% 0px -50% 0px' }
    );
    sections.forEach((s) => observer.observe(s));
    return () => observer.disconnect();
  }, []);

  const navLinks = [
    { id: 'features', label: 'Features' },
    { id: 'how-it-works', label: 'How it works' },
  ];

  useEffect(() => {
    if (!playing) {
      setTypedText(heroWords[wordIdx]); // never stop in the middle of a word
      setIsDeleting(false);
      return;
    }
    const currentWord = heroWords[wordIdx];
    const delay = isDeleting ? 55 : typedText === currentWord ? 1400 : 95;

    const timer = setTimeout(() => {
      if (!isDeleting && typedText === currentWord) {
        setIsDeleting(true);
      } else if (isDeleting && typedText === '') {
        setIsDeleting(false);
        setWordIdx((prev) => (prev + 1) % heroWords.length);
      } else if (isDeleting) {
        setTypedText(currentWord.slice(0, typedText.length - 1));
      } else {
        setTypedText(currentWord.slice(0, typedText.length + 1));
      }
    }, delay);

    return () => clearTimeout(timer);
  }, [playing, typedText, isDeleting, wordIdx]);

  useEffect(() => {
    if (!playing) return;
    const interval = setInterval(() => {
      setVisibleLines((prev) => {
        const max = JOB_LOG_FRAMES[frameIdx].length;
        if (prev >= max) {
          setFrameIdx((f) => (f + 1) % JOB_LOG_FRAMES.length);
          return 1;
        }
        return prev + 1;
      });
    }, 900);
    return () => clearInterval(interval);
  }, [playing, frameIdx]);

  // The phone menu closes on Escape, like the bell.
  useEffect(() => {
    if (!menuOpen) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return;
      setMenuOpen(false);
      menuButton.current?.focus();
    };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [menuOpen]);

  const detected = detectYoutubeUrlType(url);

  const features = [
    {
      icon: Download,
      title: 'Batch Video & Playlist Downloads',
      desc: 'Grab single videos, full playlists, or channels with range selectors, since-date filters, and speed limits.',
      tone: 'text-[var(--accent)]',
    },
    {
      icon: Captions,
      title: 'Manual & Auto Subtitles',
      desc: 'Prioritize human captions over auto-generated tracks in VTT or SRT, embedded or sidecar.',
      tone: 'text-[var(--secondary)]',
    },
    {
      icon: FileText,
      title: 'Searchable Transcripts',
      desc: 'Export clean TXT, Markdown, or JSON transcripts with clickable timestamps and batch combine.',
      tone: 'text-[var(--success)]',
    },
    {
      icon: Code2,
      title: 'Code & Repo Extractor',
      desc: 'Pull code blocks from descriptions and pinned comments into syntax-highlighted files and GitHub ZIPs.',
      tone: 'text-[var(--accent)]',
    },
    {
      icon: RefreshCw,
      title: 'FFmpeg Media Converter',
      desc: 'Convert lectures to MP3, M4A, MP4, or WebM with real-time before/after file size estimates.',
      tone: 'text-[var(--warning)]',
    },
  ];

  const steps = [
    {
      num: '01',
      title: 'Paste any YouTube URL',
      desc: 'NexTube auto-detects whether the link is a single lecture, a 50-video playlist, or a creator channel.',
    },
    {
      num: '02',
      title: 'Pick formats, captions & code',
      desc: 'Choose 1080p or audio-only, select language priority chips, and enable description/comment code scanning.',
    },
    {
      num: '03',
      title: 'Download and study offline',
      desc: 'Every video, Markdown transcript, and extracted source file is ready to download as a single file or one ZIP, kept for 24 hours.',
    },
  ];

  return (
    <div className="min-h-screen bg-[var(--bg)] text-[var(--text)] flex flex-col">
      <SkipLink />
      {/* Header */}
      <header
        className={`nav-drop fixed inset-x-0 top-0 z-40 border-b transition-[background-color,border-color,box-shadow,backdrop-filter] duration-500 ${
          scrolled || menuOpen
            ? 'bg-[var(--surface)]/80 backdrop-blur-xl border-[var(--border)] shadow-[0_12px_40px_-24px_rgba(0,0,0,0.8)]'
            : 'bg-transparent border-transparent'
        }`}
      >
        <div
          className={`max-w-[1280px] mx-auto px-4 sm:px-6 flex items-center justify-between gap-4 transition-[height] duration-500 ease-[cubic-bezier(0.2,0.8,0.2,1)] ${
            scrolled ? 'h-16' : 'h-[76px]'
          }`}
        >
          <button
            type="button"
            onClick={() => window.scrollTo({ top: 0, behavior: playing ? 'smooth' : 'auto' })}
            className="nav-item-in group rounded-xl tn-focus cursor-pointer transition-transform duration-300 hover:-translate-y-px"
            style={{ animationDelay: '120ms' }}
            title="Back to the top"
          >
            <Logo className="[&>svg]:transition-transform [&>svg]:duration-500 group-hover:[&>svg]:rotate-[-8deg] group-hover:[&>svg]:scale-110" />
          </button>

          <nav aria-label="Page sections" className="hidden md:flex items-center gap-1 p-1 rounded-full border border-[var(--border)]/70 bg-[var(--bg)]/40 backdrop-blur-md">
            {navLinks.map((link, i) => (
              <a
                key={link.id}
                href={`#${link.id}`}
                data-active={activeSection === link.id}
                className="nav-link nav-item-in px-3.5 py-1.5 rounded-full text-sm font-semibold"
                style={{ animationDelay: `${200 + i * 70}ms` }}
              >
                {link.label}
              </a>
            ))}
            {import.meta.env.DEV && (
              <button
                type="button"
                onClick={() => onNavigate('design-system')}
                className="nav-link nav-item-in px-3.5 py-1.5 rounded-full text-sm font-semibold inline-flex items-center gap-1.5 cursor-pointer"
                style={{ animationDelay: '340ms' }}
              >
                <Palette className="w-3.5 h-3.5" />
                Design System
              </button>
            )}
          </nav>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={onToggleTheme}
              aria-label={theme === 'dark' ? 'Switch to light theme' : 'Switch to dark theme'}
              className="nav-item-in group p-2 rounded-xl border border-[var(--border)] bg-[var(--bg)]/60 text-[var(--muted)] hover:text-[var(--accent)] hover:border-[var(--accent)]/40 transition-colors cursor-pointer tn-focus"
              style={{ animationDelay: '400ms' }}
            >
              <span className="block transition-transform duration-500 group-hover:rotate-[160deg]">
                {theme === 'dark' ? <Sun className="w-4 h-4" /> : <Moon className="w-4 h-4" />}
              </span>
            </button>
            <Button
              size="sm"
              onClick={() => onNavigate('dashboard')}
              className="nav-item-in nav-shimmer group relative overflow-hidden"
              style={{ animationDelay: '520ms' }}
            >
              <span className="sm:hidden">
                Open<span className="sr-only"> App</span>
              </span>
              <span className="hidden sm:inline">Open App</span>
              <ArrowRight className="w-3.5 h-3.5 transition-transform duration-300 group-hover:translate-x-0.5" />
            </Button>
            <button
              ref={menuButton}
              type="button"
              onClick={() => setMenuOpen((v) => !v)}
              aria-label={menuOpen ? 'Close menu' : 'Open menu'}
              aria-expanded={menuOpen}
              className="nav-item-in md:hidden p-2 rounded-xl border border-[var(--border)] bg-[var(--bg)]/60 text-[var(--text)] cursor-pointer tn-focus"
              style={{ animationDelay: '560ms' }}
            >
              <span className="relative block w-4 h-4">
                <Menu
                  className={`absolute inset-0 w-4 h-4 transition-all duration-300 ${
                    menuOpen ? 'opacity-0 rotate-90 scale-50' : 'opacity-100'
                  }`}
                />
                <X
                  className={`absolute inset-0 w-4 h-4 transition-all duration-300 ${
                    menuOpen ? 'opacity-100' : 'opacity-0 -rotate-90 scale-50'
                  }`}
                />
              </span>
            </button>
          </div>
        </div>

        {/* Mobile menu. Closed, it is only squashed flat, so inert keeps the Tab key out of it. */}
        <div
          inert={!menuOpen}
          className={`md:hidden grid transition-[grid-template-rows,opacity] duration-400 ease-[cubic-bezier(0.2,0.8,0.2,1)] ${
            menuOpen ? 'grid-rows-[1fr] opacity-100' : 'grid-rows-[0fr] opacity-0'
          }`}
        >
          <div className="overflow-hidden">
            <div className="px-4 pb-4 pt-1 space-y-1">
              {[
                ...navLinks.map((l) => ({ ...l, action: undefined as undefined | (() => void) })),
                ...(import.meta.env.DEV
                  ? [{ id: 'design-system', label: 'Design System', action: () => onNavigate('design-system') }]
                  : []),
              ].map((item, i) => (
                <a
                  key={item.id}
                  href={item.action ? undefined : `#${item.id}`}
                  onClick={() => {
                    setMenuOpen(false);
                    item.action?.();
                  }}
                  className={`flex items-center justify-between px-3 py-3 rounded-xl border border-[var(--border)] bg-[var(--bg)]/60 text-sm font-semibold cursor-pointer transition-all duration-500 ${
                    menuOpen ? 'translate-y-0 opacity-100' : '-translate-y-2 opacity-0'
                  } ${activeSection === item.id ? 'text-[var(--accent)] border-[var(--accent)]/40' : 'text-[var(--text)]'}`}
                  style={{ transitionDelay: menuOpen ? `${80 + i * 50}ms` : '0ms' }}
                >
                  {item.label}
                  <ArrowRight className="w-3.5 h-3.5 text-[var(--accent)]" />
                </a>
              ))}
            </div>
          </div>
        </div>

        {/* Reading progress */}
        <div
          ref={progressRef}
          aria-hidden="true"
          className="absolute left-0 right-0 -bottom-px h-[2px] origin-left bg-gradient-to-r from-[var(--accent-fill)] via-[var(--accent-fill)] to-[var(--secondary-fill)] shadow-[0_0_12px_rgba(var(--accent-rgb),0.7)]"
          style={{ transform: 'scaleX(0)' }}
        />
      </header>

      <main id="main" tabIndex={-1}>
      {/* Hero — Full-bleed photo background + Split Interactive Preview */}
      <section className="relative overflow-hidden border-b border-[var(--border)]">
        {/* Background glow: plain CSS (no photo), so the page loads nothing from another site. A theme-aware scrim below keeps the text legible. */}
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-0"
          style={{
            opacity: 'var(--hero-img-opacity)',
            background: [
              'radial-gradient(60% 55% at 50% -5%, color-mix(in srgb, var(--accent) 38%, transparent), transparent 70%)',
              'radial-gradient(35% 40% at 14% 32%, color-mix(in srgb, var(--accent) 16%, transparent), transparent 72%)',
              'radial-gradient(35% 40% at 86% 28%, color-mix(in srgb, var(--accent) 14%, transparent), transparent 72%)',
            ].join(', '),
          }}
        />
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-0"
          style={{
            background:
              'linear-gradient(to bottom, var(--hero-scrim-top) 0%, var(--hero-scrim-mid) 45%, var(--bg) 100%)',
          }}
        />

        <div className="max-w-[1180px] mx-auto px-4 sm:px-6 pt-32 pb-12 sm:pt-40 sm:pb-20 lg:pt-48 relative">
          <div className="text-center max-w-3xl mx-auto space-y-5">
            <h1 className="font-serif text-[2.75rem] sm:text-6xl lg:text-[76px] font-bold tracking-[-0.02em] text-[var(--text)] leading-[1.02] min-h-[1.15em]">
              <span className="sr-only">{heroWords.join(' ')}</span>
              <span aria-hidden="true" className="text-[var(--text)]">
                {typedText}
              </span>
              <span
                aria-hidden="true"
                className="inline-block w-[3px] h-[0.88em] bg-[var(--accent-fill)] ml-1.5 align-middle animate-pulse"
              />
            </h1>
            <p className="font-serif text-[17px] sm:text-xl text-[var(--hero-lede)] max-w-2xl mx-auto leading-relaxed">
              Paste a YouTube link and get videos, playlists, audio, subtitles, transcripts, and
              extracted source code—no sign-up, nothing to install, files kept for 24 hours.
            </p>

            {/* Command-Style URL Detect Box */}
            <form
              onSubmit={(e) => {
                e.preventDefault();
                onDetectAndGo(url || SAMPLE_PLAYLIST_URL);
              }}
              className="mt-7 sm:mt-8 max-w-2xl mx-auto tn-card tn-field-box p-2 flex flex-col sm:flex-row items-stretch sm:items-center gap-2"
            >
              <div className="relative flex-1 flex items-center">
                <Link2 className="w-4 h-4 text-[var(--muted)] absolute left-3 pointer-events-none" />
                <input
                  type="text"
                  aria-label="YouTube link"
                  value={url}
                  onChange={(e) => onUrlChange(e.target.value)}
                  placeholder="Paste a YouTube video, playlist, or @channel URL..."
                  className="w-full bg-transparent pl-9 pr-24 py-2.5 text-sm font-mono text-[var(--text)] placeholder:text-[var(--muted)] tn-focus-parent"
                />
                {detected !== 'unknown' && (
                  <span className="absolute right-2">
                    <StatusBadge tone={detected === 'playlist' ? 'cyan' : 'violet'}>
                      {detected.toUpperCase()}
                    </StatusBadge>
                  </span>
                )}
              </div>
              <Button type="submit" size="lg" icon={<Sparkles className="w-4 h-4" />}>
                Detect &amp; Continue
              </Button>
            </form>

            {/* Quick Workflow Jumps + Sample */}
            <div className="flex flex-wrap items-center justify-center gap-2 text-xs text-[var(--muted)] pt-1">
              <span>Try sample:</span>
              <button
                type="button"
                onClick={() => onUrlChange(SAMPLE_PLAYLIST_URL)}
                className="font-mono text-[var(--accent)] hover:underline cursor-pointer"
              >
                Scripting for Artists (Python playlist)
              </button>
              <span>·</span>
              <button
                type="button"
                onClick={() => onNavigate('code-extractor')}
                className="hover:text-[var(--text)] cursor-pointer"
              >
                Code Extractor
              </button>
              <span>·</span>
              <button
                type="button"
                onClick={() => onNavigate('transcripts')}
                className="hover:text-[var(--text)] cursor-pointer"
              >
                Transcripts
              </button>
              <span>·</span>
              <button
                type="button"
                onClick={() => onNavigate('dashboard')}
                className="inline-flex items-center gap-1 text-[var(--text)] font-medium hover:text-[var(--accent)] cursor-pointer"
              >
                Explore Dashboard <ArrowRight className="w-3 h-3" />
              </button>
            </div>

            {/* Developer Telemetry Strip */}
            <div className="pt-4 flex flex-wrap items-center justify-center gap-x-6 gap-y-2 text-[11px] font-mono text-[var(--muted)]">
              <span className="inline-flex items-center gap-1.5">
                <CheckCircle2 className="w-3.5 h-3.5 text-[var(--success)]" />
                No install · runs in your browser
              </span>
              <span className="inline-flex items-center gap-1.5">
                <Cpu className="w-3.5 h-3.5 text-[var(--accent)]" />
                FFmpeg conversion on the server
              </span>
              <span className="inline-flex items-center gap-1.5">
                <HardDrive className="w-3.5 h-3.5 text-[var(--secondary)]" />
                No sign-up · files kept 24 h
              </span>
              <span className="inline-flex items-center gap-1.5">
                <FileCode2 className="w-3.5 h-3.5 text-[var(--warning)]" />
                MP4 · MD · SRT · ZIP
              </span>
            </div>
          </div>

          {/* Split Interactive Product Preview (Job Log + Synced Output) */}
          <div className="mt-12 max-w-5xl mx-auto tn-card overflow-hidden border border-[var(--border)] shadow-[var(--shadow-hero)]">
            {/* Window Chrome + Interactive Scenario Tabs */}
            <div className="px-4 py-2.5 bg-[var(--surface)] border-b border-[var(--border)] flex flex-wrap items-center justify-between gap-3">
              <div className="flex items-center gap-2">
                <span className="w-2.5 h-2.5 rounded-full bg-[var(--error)]" />
                <span className="w-2.5 h-2.5 rounded-full bg-[var(--warning)]" />
                <span className="w-2.5 h-2.5 rounded-full bg-[var(--success)]" />
                <span className="ml-2 text-xs font-mono text-[var(--muted)] flex items-center gap-1.5">
                  <Terminal className="w-3.5 h-3.5 text-[var(--accent)]" />
                  Example job log
                </span>
                <button
                  type="button"
                  onClick={() => setPlaying((v) => !v)}
                  aria-label={playing ? 'Pause the animations' : 'Play the animations'}
                  title={playing ? 'Pause the animations' : 'Play the animations'}
                  className="p-1.5 rounded-md text-[var(--muted)] hover:text-[var(--text)] hover:bg-[var(--elevated)] cursor-pointer"
                >
                  {playing ? <Pause className="w-3.5 h-3.5" /> : <Play className="w-3.5 h-3.5" />}
                </button>
              </div>
              <div className="w-full sm:w-auto overflow-x-auto">
                <div role="group" aria-label="Example" className="w-max flex items-center gap-1 bg-[var(--bg)] p-1 rounded-lg border border-[var(--border)]">
                {[
                  { label: '01. Fetch Playlist', idx: 0 },
                  { label: '02. Extract Code', idx: 1 },
                  { label: '03. Convert Audio', idx: 2 },
                ].map((tab) => (
                  <button
                    key={tab.idx}
                    type="button"
                    aria-pressed={frameIdx === tab.idx}
                    onClick={() => {
                      setPlaying(false); // stay on the chosen example
                      setFrameIdx(tab.idx);
                      setVisibleLines(JOB_LOG_FRAMES[tab.idx].length);
                    }}
                    className={`px-2.5 py-1 rounded-md text-[11px] font-mono transition-colors cursor-pointer ${
                      frameIdx === tab.idx
                        ? 'bg-[var(--elevated)] text-[var(--accent)] border border-[var(--border)]'
                        : 'text-[var(--muted)] hover:text-[var(--text)] border border-transparent'
                    }`}
                  >
                    {tab.label}
                  </button>
                ))}
                </div>
              </div>
            </div>

            <div className="grid grid-cols-1 lg:grid-cols-12 divide-y lg:divide-y-0 lg:divide-x divide-[var(--border)] bg-[var(--code-bg)]">
              {/* Left: Live Job Log */}
              <div className="lg:col-span-7 p-4 sm:p-5 font-mono text-[11px] sm:text-[13px] space-y-2 min-h-[200px] overflow-hidden">
                {JOB_LOG_FRAMES[frameIdx].slice(0, visibleLines).map((line, i) => {
                  const isCmd = line.startsWith('▶');
                  const isDone = line.includes('✓');
                  return (
                    <div
                      key={i}
                      className={`whitespace-pre-wrap break-words ${
                        isCmd
                          ? 'text-[var(--accent)] font-semibold'
                          : isDone
                            ? 'text-[var(--success)]'
                            : 'text-[var(--text)]/90'
                      }`}
                    >
                      {line}
                    </div>
                  );
                })}
                <div className="inline-block w-2 h-4 bg-[var(--accent-fill)] animate-pulse align-middle" />
              </div>

              {/* Right: Synced Output Artifact */}
              <div className="lg:col-span-5 p-4 sm:p-5 bg-[var(--surface)]/50 flex flex-col justify-between gap-4">
                {frameIdx === 0 && (
                  <div className="space-y-3">
                    <div className="flex items-center justify-between">
                      <span className="text-[11px] font-mono uppercase text-[var(--muted)]">
                        Artifact Preview
                      </span>
                      <StatusBadge tone="success" dot>
                        7/7 Ready
                      </StatusBadge>
                    </div>
                    <div className="p-3 rounded-lg bg-[var(--bg)] border border-[var(--border)] space-y-2">
                      <div className="text-xs font-semibold">
                        Bro Code / Java 21 Masterclass
                      </div>
                      <div className="text-[11px] font-mono text-[var(--muted)]">
                        01-java-setup.mp4 · 184.2 MiB · 1080p
                      </div>
                      <div className="flex flex-wrap gap-1 pt-1">
                        <StatusBadge tone="cyan">Video</StatusBadge>
                        <StatusBadge tone="success">Transcript .md</StatusBadge>
                        <StatusBadge tone="violet">Code .java</StatusBadge>
                      </div>
                    </div>
                  </div>
                )}

                {frameIdx === 1 && (
                  <div className="space-y-3">
                    <div className="flex items-center justify-between">
                      <span className="text-[11px] font-mono uppercase text-[var(--muted)]">
                        Extracted Source
                      </span>
                      <StatusBadge tone="cyan">Pinned comment</StatusBadge>
                    </div>
                    <pre className="p-3 rounded-lg bg-[var(--bg)] border border-[var(--border)] text-[11px] font-mono text-[var(--text)] overflow-x-auto leading-relaxed">
{`export type ApiResult<T> =
  | { ok: true; data: T }
  | { ok: false; error: string };`}
                    </pre>
                  </div>
                )}

                {frameIdx === 2 && (
                  <div className="space-y-3">
                    <div className="flex items-center justify-between">
                      <span className="text-[11px] font-mono uppercase text-[var(--muted)]">
                        FFmpeg Size Delta
                      </span>
                      <StatusBadge tone="success">-91% smaller</StatusBadge>
                    </div>
                    <div className="p-3 rounded-lg bg-[var(--bg)] border border-[var(--border)] flex items-center justify-between font-mono text-xs">
                      <div>
                        <div className="text-[10px] text-[var(--muted)]">INPUT MP4</div>
                        <div className="font-bold">510 MB</div>
                      </div>
                      <ArrowRight className="w-4 h-4 text-[var(--accent)]" />
                      <div className="text-right">
                        <div className="text-[10px] text-[var(--muted)]">OUTPUT MP3</div>
                        <div className="font-bold text-[var(--success)]">45.8 MB</div>
                      </div>
                    </div>
                  </div>
                )}

                <button
                  type="button"
                  onClick={() => onDetectAndGo(url || SAMPLE_PLAYLIST_URL)}
                  className="w-full py-2 px-3 rounded-lg border border-[var(--border)] bg-[var(--bg)] hover:border-[var(--accent)]/60 text-xs font-medium text-[var(--text)] flex items-center justify-between transition-colors cursor-pointer"
                >
                  <span>Try this workflow in workspace</span>
                  <ArrowRight className="w-3.5 h-3.5 text-[var(--accent)]" />
                </button>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* Feature Grid */}
      <section id="features" className="max-w-[1200px] mx-auto px-4 sm:px-6 py-12 sm:py-16">
        <div className="mb-10">
          <span className="text-xs font-mono uppercase tracking-wider text-[var(--accent)]">
            Capabilities
          </span>
          <h2 className="text-2xl sm:text-3xl font-bold mt-1">
            Everything you need to learn from video
          </h2>
        </div>
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
          {features.map((f) => {
            const Icon = f.icon;
            return (
              <div key={f.title} className="tn-card p-5 space-y-3 hover:border-[var(--accent)]/40 transition-colors">
                <div className={`w-10 h-10 rounded-lg bg-[var(--elevated)] border border-[var(--border)] flex items-center justify-center ${f.tone}`}>
                  <Icon className="w-5 h-5" />
                </div>
                <h3 className="text-base font-semibold text-[var(--text)]">{f.title}</h3>
                <p className="text-sm text-[var(--muted)] leading-relaxed">{f.desc}</p>
              </div>
            );
          })}
        </div>
      </section>

      {/* 3-Step How It Works */}
      <section id="how-it-works" className="border-t border-[var(--border)] bg-[var(--surface)]/50">
        <div className="max-w-[1200px] mx-auto px-4 sm:px-6 py-12 sm:py-16">
          <div className="mb-10">
            <span className="text-xs font-mono uppercase tracking-wider text-[var(--secondary)]">
              Workflow
            </span>
            <h2 className="text-2xl sm:text-3xl font-bold mt-1">How NexTube works</h2>
          </div>
          <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
            {steps.map((s) => (
              <div key={s.num} className="tn-card p-6 space-y-3">
                <div className="text-xs font-mono font-bold text-[var(--accent)] px-2 py-0.5 rounded bg-[var(--accent)]/12 border border-[var(--accent)]/30 inline-block">
                  STEP {s.num}
                </div>
                <h3 className="text-lg font-semibold">{s.title}</h3>
                <p className="text-sm text-[var(--muted)] leading-relaxed">{s.desc}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      </main>

      {/* Footer */}
      <footer className="mt-auto border-t border-[var(--border)] bg-[var(--surface)]">
        <div className="max-w-[1200px] mx-auto px-4 sm:px-6 py-6 flex flex-col sm:flex-row items-center justify-between gap-4 text-xs text-[var(--muted)]">
          <div className="flex items-center gap-2">
            <ShieldCheck className="w-4 h-4 text-[var(--success)] shrink-0" />
            <span>
              Use only content you have the right to download. Respect creator licenses and platform terms.
            </span>
          </div>
          <div className="flex items-center gap-4">
            {import.meta.env.DEV && (
              <button
                type="button"
                onClick={() => onNavigate('design-system')}
                className="hover:text-[var(--text)] cursor-pointer"
              >
                Design System
              </button>
            )}
            <button
              type="button"
              onClick={() => onNavigate('dashboard')}
              className="text-[var(--accent)] hover:underline cursor-pointer"
            >
              Launch Workspace →
            </button>
          </div>
        </div>
      </footer>
    </div>
  );
};
