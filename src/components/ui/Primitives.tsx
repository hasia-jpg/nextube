import React from 'react';
import { AlertTriangle, Check, Info, X, XCircle } from 'lucide-react';

/* ---------------- BUTTON ---------------- */
interface ButtonProps extends React.ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: 'primary' | 'secondary' | 'ghost' | 'danger' | 'outline';
  size?: 'sm' | 'md' | 'lg';
  icon?: React.ReactNode;
}

export const Button: React.FC<ButtonProps> = ({
  variant = 'primary',
  size = 'md',
  icon,
  children,
  className = '',
  ...rest
}) => {
  const base =
    'inline-flex items-center justify-center gap-2 font-medium rounded-lg transition-all duration-150 cursor-pointer disabled:opacity-45 disabled:cursor-not-allowed tn-focus whitespace-nowrap';
  const sizes = {
    sm: 'text-xs px-2.5 py-1.5',
    md: 'text-sm px-3.5 py-2',
    lg: 'text-sm px-5 py-2.5',
  };
  const variants = {
    primary:
      'bg-[var(--accent-fill)] text-[var(--on-accent)] hover:brightness-110 active:brightness-95 font-semibold shadow-[0_1px_0_rgba(255,255,255,0.25)_inset,0_1px_2px_rgba(120,72,10,0.3)]',
    secondary:
      'bg-[var(--secondary)]/12 text-[var(--secondary)] border border-[var(--secondary)]/35 hover:bg-[var(--secondary)]/20',
    outline:
      'bg-[var(--surface)] text-[var(--text)] border border-[var(--border)] shadow-[var(--shadow-card)] hover:bg-[var(--hover)] hover:border-[var(--border-strong)]',
    ghost: 'bg-transparent text-[var(--muted)] hover:text-[var(--text)] hover:bg-[var(--hover)]',
    danger:
      'bg-[var(--error)]/10 text-[var(--error)] border border-[var(--error)]/35 hover:bg-[var(--error)]/18',
  };

  return (
    <button className={`${base} ${sizes[size]} ${variants[variant]} ${className}`} {...rest}>
      {icon}
      {children}
    </button>
  );
};

/* ---------------- STATUS BADGE ---------------- */
export type BadgeTone = 'cyan' | 'violet' | 'success' | 'warning' | 'error' | 'neutral';

export const StatusBadge: React.FC<{
  tone?: BadgeTone;
  dot?: boolean;
  children: React.ReactNode;
  className?: string;
}> = ({ tone = 'neutral', dot = false, children, className = '' }) => {
  const tones: Record<BadgeTone, string> = {
    cyan: 'bg-[var(--accent)]/12 text-[var(--accent)] border-[var(--accent)]/30',
    violet: 'bg-[var(--secondary)]/15 text-[var(--secondary)] border-[var(--secondary)]/35',
    success: 'bg-[var(--success)]/12 text-[var(--success)] border-[var(--success)]/30',
    warning: 'bg-[var(--warning)]/12 text-[var(--warning)] border-[var(--warning)]/30',
    error: 'bg-[var(--error)]/12 text-[var(--error)] border-[var(--error)]/30',
    neutral: 'bg-[var(--elevated)] text-[var(--muted)] border-[var(--border)]',
  };
  const dotColor: Record<BadgeTone, string> = {
    cyan: 'bg-[var(--accent-fill)]',
    violet: 'bg-[var(--secondary)]',
    success: 'bg-[var(--success)]',
    warning: 'bg-[var(--warning)]',
    error: 'bg-[var(--error)]',
    neutral: 'bg-[var(--muted)]',
  };

  return (
    <span
      className={`inline-flex items-center gap-1.5 px-2 py-0.5 rounded-md border text-[11px] font-medium font-mono leading-tight ${tones[tone]} ${className}`}
    >
      {dot && <span className={`w-1.5 h-1.5 rounded-full ${dotColor[tone]}`} />}
      {children}
    </span>
  );
};

/* ---------------- TOGGLE ---------------- */
export const Toggle: React.FC<{
  checked: boolean;
  onChange: (checked: boolean) => void;
  label?: string;
  description?: string;
}> = ({ checked, onChange, label, description }) => {
  return (
    <label className="flex items-center justify-between gap-3 cursor-pointer select-none">
      {(label || description) && (
        <div className="min-w-0">
          {label && <div className="text-sm font-medium text-[var(--text)]">{label}</div>}
          {description && <div className="text-xs text-[var(--muted)]">{description}</div>}
        </div>
      )}
      <button
        type="button"
        role="switch"
        aria-checked={checked}
        onClick={() => onChange(!checked)}
        className={`relative inline-flex h-5 w-9 shrink-0 items-center rounded-full border transition-colors tn-focus ${
          checked
            ? 'bg-[var(--accent-fill)] border-[var(--accent-fill)]'
            : 'bg-[var(--field-border)] border-[var(--field-border)]'
        }`}
      >
        <span
          className={`inline-block h-3.5 w-3.5 transform rounded-full shadow-[0_1px_2px_rgba(0,0,0,0.3)] transition-transform ${
            checked ? 'translate-x-4.5 bg-[var(--on-accent)]' : 'translate-x-0.5 bg-white'
          }`}
        />
      </button>
    </label>
  );
};

/* ---------------- SEGMENTED CONTROL ---------------- */
export function SegmentedControl<T extends string>({
  options,
  value,
  onChange,
  size = 'md',
  label,
}: {
  /** What the choice is about, for screen readers. */
  label: string;
  options: { label: string; value: T; icon?: React.ReactNode }[];
  value: T;
  onChange: (val: T) => void;
  size?: 'sm' | 'md';
}) {
  return (
    <div role="group" aria-label={label} className="max-w-full inline-flex items-center p-1 rounded-lg bg-[var(--elevated)] border border-[var(--border)] gap-0.5 overflow-x-auto">
      {options.map((opt) => {
        const active = opt.value === value;
        return (
          <button
            key={opt.value}
            type="button"
            aria-pressed={active}
            onClick={() => onChange(opt.value)}
            className={`inline-flex items-center gap-1.5 rounded-md font-medium transition-all cursor-pointer ${
              size === 'sm' ? 'px-2.5 py-1 text-xs' : 'px-3 py-1.5 text-xs sm:text-sm'
            } ${
              active
                ? 'bg-[var(--surface)] text-[var(--text)] border border-[var(--field-border)] shadow-[var(--shadow-card)]'
                : 'text-[var(--muted)] hover:text-[var(--text)] border border-transparent'
            }`}
          >
            {opt.icon}
            {opt.label}
          </button>
        );
      })}
    </div>
  );
}

/* ---------------- CHOICE GROUP ---------------- */
/** A row of chips with the name of the choice, which screen readers say when they enter it. */
export const ChoiceGroup: React.FC<{ label: string; children: React.ReactNode }> = ({ label, children }) => (
  <div role="group" aria-label={label} className="flex flex-wrap gap-1.5">
    {children}
  </div>
);

/* ---------------- CHIP ---------------- */
export const Chip: React.FC<{
  selected?: boolean;
  onClick?: () => void;
  children: React.ReactNode;
  mono?: boolean;
}> = ({ selected = false, onClick, children, mono = false }) => {
  return (
    <button
      type="button"
      aria-pressed={selected}
      onClick={onClick}
      className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md text-xs font-medium border transition-all cursor-pointer tn-focus ${
        mono ? 'font-mono' : ''
      } ${
        selected
          ? 'bg-[var(--accent)]/12 text-[var(--accent)] border-[var(--accent)]'
          : 'bg-[var(--surface)] text-[var(--muted)] border-[var(--border)] hover:text-[var(--text)] hover:border-[var(--border-strong)] hover:bg-[var(--hover)]'
      }`}
    >
      {children}
    </button>
  );
};

/* ---------------- PROGRESS BAR ---------------- */
export const ProgressBar: React.FC<{
  value: number;
  tone?: 'cyan' | 'violet' | 'success' | 'warning' | 'error';
  height?: 'sm' | 'md';
  /** What is progressing, for screen readers. */
  label: string;
}> = ({ value, tone = 'cyan', height = 'md', label }) => {
  const clamped = Math.max(0, Math.min(100, value));
  const fills = {
    cyan: 'bg-[var(--accent-fill)]',
    violet: 'bg-[var(--secondary)]',
    success: 'bg-[var(--success)]',
    warning: 'bg-[var(--warning)]',
    error: 'bg-[var(--error)]',
  };
  return (
    <div
      role="progressbar"
      aria-label={label}
      aria-valuemin={0}
      aria-valuemax={100}
      aria-valuenow={Math.round(clamped)}
      className={`w-full rounded-full bg-[var(--bg)] border border-[var(--border)] overflow-hidden ${
        height === 'sm' ? 'h-1.5' : 'h-2.5'
      }`}
    >
      <div
        className={`h-full rounded-full transition-all duration-300 ${fills[tone]}`}
        style={{ width: `${clamped}%` }}
      />
    </div>
  );
};

/* ---------------- BANNER ---------------- */
export const Banner: React.FC<{
  tone: 'warning' | 'error' | 'info' | 'success';
  title: string;
  description: string;
  action?: React.ReactNode;
  onDismiss?: () => void;
}> = ({ tone, title, description, action, onDismiss }) => {
  const styles = {
    warning: 'border-[var(--warning)]/40 bg-[var(--warning)]/10 text-[var(--warning)]',
    error: 'border-[var(--error)]/40 bg-[var(--error)]/10 text-[var(--error)]',
    info: 'border-[var(--accent)]/40 bg-[var(--accent)]/10 text-[var(--accent)]',
    success: 'border-[var(--success)]/40 bg-[var(--success)]/10 text-[var(--success)]',
  };
  const Icon =
    tone === 'warning'
      ? AlertTriangle
      : tone === 'error'
        ? XCircle
        : tone === 'success'
          ? Check
          : Info;

  return (
    <div
      role={tone === 'error' ? 'alert' : undefined}
      className={`rounded-xl border p-3.5 flex flex-col sm:flex-row sm:items-start justify-between gap-3 ${styles[tone]}`}
    >
      <div className="flex items-start gap-2.5 min-w-0">
        <Icon className="w-4 h-4 shrink-0 mt-0.5" />
        <div className="min-w-0">
          <div className="text-sm font-semibold text-[var(--text)]">{title}</div>
          <div className="text-xs text-[var(--muted)] mt-0.5">{description}</div>
        </div>
      </div>
      <div className="flex items-center gap-2 shrink-0">
        {action}
        {onDismiss && (
          <button
            type="button"
            onClick={onDismiss}
            aria-label="Dismiss"
            className="p-1 rounded-md text-[var(--muted)] hover:text-[var(--text)] cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        )}
      </div>
    </div>
  );
};

/* ---------------- STATUS TEXT ---------------- */
/** Says a change out loud to screen readers and shows nothing. Keep it mounted and change its text. */
export const LiveStatus: React.FC<{ children: React.ReactNode }> = ({ children }) => (
  <p role="status" className="sr-only">
    {children}
  </p>
);

/* ---------------- SKELETON & EMPTY ---------------- */
export const SkeletonCard: React.FC = () => (
  <div aria-hidden="true" className="tn-card p-4 space-y-3 animate-pulse">
    <div className="h-32 rounded-lg bg-[var(--elevated)]" />
    <div className="h-4 w-3/4 rounded bg-[var(--elevated)]" />
    <div className="h-3 w-1/2 rounded bg-[var(--elevated)]" />
  </div>
);

export const EmptyState: React.FC<{
  icon: React.ReactNode;
  title: string;
  description: string;
  action?: React.ReactNode;
}> = ({ icon, title, description, action }) => (
  <div className="tn-card p-6 sm:p-10 text-center flex flex-col items-center justify-center">
    <div className="w-12 h-12 rounded-xl bg-[var(--elevated)] border border-[var(--border)] flex items-center justify-center text-[var(--muted)] mb-3">
      {icon}
    </div>
    <h2 className="text-base font-semibold text-[var(--text)]">{title}</h2>
    <p className="text-xs sm:text-sm text-[var(--muted)] max-w-md mt-1">{description}</p>
    {action && <div className="mt-4">{action}</div>}
  </div>
);
