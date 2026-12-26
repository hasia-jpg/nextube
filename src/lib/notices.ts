import type { QueueJob } from '../types/nextube';

/** A line in the bell menu: a job that finished while the page was open. */
export interface Notice {
  id: string;
  title: string;
  detail: string;
  failed: boolean;
  /** Milliseconds since 1970. */
  at: number;
  read: boolean;
}

export const MAX_NOTICES = 20;

const NOTIFY_KEY = 'nextube.pref.notify';

/** What to tell the person about a job, or null when there is nothing to tell (they cancelled it, or it still runs). */
export function noticeFor(job: QueueJob, now: number = Date.now()): Notice | null {
  if (job.state !== 'completed' && job.state !== 'failed') return null;
  const failed = job.state === 'failed';
  return {
    id: `${job.id}-${now}`, // a retried job can finish more than once
    title: job.title,
    detail: failed ? (job.failureReason ?? 'The job failed.') : 'Finished. The files are ready.',
    failed,
    at: now,
    read: false,
  };
}

export function addNotice(notices: readonly Notice[], notice: Notice): Notice[] {
  return [notice, ...notices].slice(0, MAX_NOTICES);
}

export type NotifySupport = 'unsupported' | 'blocked' | 'off' | 'on';

function wanted(): boolean {
  try {
    return globalThis.localStorage?.getItem(NOTIFY_KEY) === '1';
  } catch {
    return false;
  }
}

function remember(on: boolean): void {
  try {
    globalThis.localStorage?.setItem(NOTIFY_KEY, on ? '1' : '0');
  } catch {
    // not saved: the choice cannot be kept in this browser
  }
}

/** Browsers only offer notifications on https and localhost. */
export function browserNotifications(): NotifySupport {
  const api = globalThis.Notification;
  if (!api) return 'unsupported';
  if (api.permission === 'denied') return 'blocked';
  return wanted() && api.permission === 'granted' ? 'on' : 'off';
}

/** Turns browser notifications on (asking for permission the first time) or off. Returns the new state. */
export async function setBrowserNotifications(on: boolean): Promise<NotifySupport> {
  const api = globalThis.Notification;
  if (api && on && api.permission === 'default') await api.requestPermission();
  remember(on && api?.permission === 'granted');
  return browserNotifications();
}

/** Shows the notice outside the page. Does nothing when it is switched off or the browser refuses. */
export function showBrowserNotification(notice: Notice, onOpen: () => void): void {
  if (browserNotifications() !== 'on') return;
  try {
    const shown = new Notification(notice.failed ? 'Job failed' : 'Job finished', {
      body: `${notice.title}\n${notice.detail}`,
      icon: '/favicon.png',
      tag: notice.id,
    });
    shown.onclick = () => {
      window.focus();
      onOpen();
      shown.close();
    };
  } catch {
    // Chrome on Android only allows notifications from a service worker; the bell menu still has it
  }
}
