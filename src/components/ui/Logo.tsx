import React from 'react';

interface LogoProps {
  /** Render the icon mark only, with no wordmark. */
  compact?: boolean;
  /** Extra classes for the wordmark wrapper, e.g. "hidden lg:block" to hide it responsively. */
  textClassName?: string;
  className?: string;
}

export const Logo: React.FC<LogoProps> = ({
  compact = false,
  textClassName = '',
  className = '',
}) => {
  return (
    <div className={`inline-flex items-center gap-2.5 select-none ${className}`}>
      <svg
        width="30"
        height="30"
        viewBox="0 0 32 32"
        fill="none"
        xmlns="http://www.w3.org/2000/svg"
        aria-hidden="true"
        className="shrink-0"
      >
        <rect
          x="2"
          y="2"
          width="28"
          height="28"
          rx="8"
          style={{ fill: 'var(--elevated)', stroke: 'var(--border)' }}
          strokeWidth="1.5"
        />
        {/* Node connectors */}
        <path
          d="M8.5 9.5L13 13M23.5 9.5L19 13M16 22.5V26"
          style={{ stroke: "var(--accent-fill)" }}
          strokeWidth="1.5"
          strokeLinecap="round"
        />
        {/* Outer network nodes */}
        <circle cx="8" cy="9" r="2" style={{ fill: "var(--accent-fill)" }} />
        <circle cx="24" cy="9" r="2" style={{ fill: "var(--secondary-fill)" }} />
        <circle cx="16" cy="26" r="2" style={{ fill: "var(--accent-fill)" }} />
        {/* Play button core */}
        <path
          d="M13 11.5L21 16L13 20.5V11.5Z"
          style={{ fill: 'var(--accent-fill)', stroke: 'var(--accent-fill)' }}
          strokeWidth="1.2"
          strokeLinejoin="round"
        />
      </svg>
      {!compact && (
        // The wrapper carries no display class of its own, so a responsive
        // `hidden` from textClassName is never overridden.
        <span className={textClassName}>
          <span className="flex items-baseline gap-1.5">
            <span className="font-heading text-[17px] font-bold tracking-[-0.035em] text-[var(--text)]">
              Nex<span className="text-[var(--accent)]">Tube</span>
            </span>
            <span className="hidden sm:inline-block text-[10px] font-mono uppercase tracking-wider px-1.5 py-0.5 rounded bg-[var(--elevated)] text-[var(--muted)] border border-[var(--border)]">
              v2.4
            </span>
          </span>
        </span>
      )}
    </div>
  );
};
