import React, { useEffect, useRef, useState } from 'react';
import { AlertCircle, Bell, CheckCircle2 } from 'lucide-react';
import { formatCreatedAt } from '../../lib/jobs';
import { Notice } from '../../lib/notices';

interface NotificationsMenuProps {
  notices: Notice[];
  /** The person has seen the list. */
  onRead: () => void;
  onClear: () => void;
  onOpenQueue: () => void;
}

/** The bell: jobs that finished or failed while the page was open. */
export const NotificationsMenu: React.FC<NotificationsMenuProps> = ({ notices, onRead, onClear, onOpenQueue }) => {
  const [open, setOpen] = useState(false);
  const box = useRef<HTMLDivElement>(null);
  const bell = useRef<HTMLButtonElement>(null);
  const unread = notices.filter((n) => !n.read).length;

  useEffect(() => {
    if (!open) return;
    const onPointer = (e: PointerEvent) => {
      if (!box.current?.contains(e.target as Node)) setOpen(false);
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return;
      setOpen(false);
      bell.current?.focus();
    };
    document.addEventListener('pointerdown', onPointer);
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('pointerdown', onPointer);
      document.removeEventListener('keydown', onKey);
    };
  }, [open]);

  // whatever is on screen while the list is open counts as read
  useEffect(() => {
    if (open && unread > 0) onRead();
  }, [open, unread, onRead]);

  return (
    <div className="relative" ref={box}>
      <button
        ref={bell}
        type="button"
        onClick={() => setOpen((v) => !v)}
        aria-label={unread > 0 ? `Notifications, ${unread} unread` : 'Notifications'}
        aria-expanded={open}
        className="p-2 rounded-xl border border-[var(--border)] bg-[var(--bg)] text-[var(--muted)] hover:text-[var(--text)] hover:border-[var(--border-strong)] hover:bg-[var(--elevated)] transition-colors cursor-pointer tn-focus relative"
      >
        <Bell className="w-4 h-4" />
        {unread > 0 && (
          <span className="absolute top-1.5 right-1.5 w-2 h-2 rounded-full bg-[var(--accent-fill)] ring-2 ring-[var(--bg)] shadow-[0_0_8px_rgba(var(--accent-rgb),0.8)]" />
        )}
      </button>

      {open && (
        <section
          aria-label="Notifications"
          className="absolute right-0 mt-2 w-[calc(100vw-1.5rem)] max-w-80 tn-card p-3 shadow-2xl z-50 space-y-2"
        >
          <div className="flex items-center justify-between pb-2 border-b border-[var(--border)]">
            <h2 className="text-xs font-semibold">Notifications</h2>
            {notices.length > 0 && (
              <button
                type="button"
                onClick={() => {
                  bell.current?.focus(); // this button disappears with the list
                  onClear();
                }}
                className="text-xs text-[var(--accent)] hover:underline cursor-pointer tn-focus rounded"
              >
                Clear all
              </button>
            )}
          </div>
          {notices.length === 0 ? (
            <p className="py-3 text-xs text-[var(--muted)]">
              Nothing yet. Jobs that finish or fail while this page is open are listed here.
            </p>
          ) : (
            <ul className="space-y-2 max-h-80 overflow-y-auto">
              {notices.map((notice) => (
                <li key={notice.id}>
                  <button
                    type="button"
                    onClick={() => {
                      setOpen(false);
                      bell.current?.focus();
                      onOpenQueue();
                    }}
                    className="w-full p-2 rounded-lg bg-[var(--bg)] border border-[var(--border)] hover:border-[var(--border-strong)] text-left text-xs flex items-start gap-2 cursor-pointer tn-focus"
                  >
                    {notice.failed ? (
                      <AlertCircle className="w-4 h-4 text-[var(--error)] shrink-0" aria-hidden="true" />
                    ) : (
                      <CheckCircle2 className="w-4 h-4 text-[var(--success)] shrink-0" aria-hidden="true" />
                    )}
                    <span className="min-w-0 space-y-0.5">
                      <span className="block font-medium text-[var(--text)] truncate">{notice.title}</span>
                      <span className="block text-[var(--muted)]">{notice.detail}</span>
                      <span className="block text-[var(--muted)]">
                        {formatCreatedAt(new Date(notice.at).toISOString())}
                      </span>
                    </span>
                  </button>
                </li>
              ))}
            </ul>
          )}
        </section>
      )}
    </div>
  );
};
