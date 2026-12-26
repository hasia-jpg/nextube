import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, test, vi } from 'vitest';
import App from './App';
import { fakeServer, inspected, serverJob, video } from './test/fakeServer';

/** Live events, sent by the test. */
class FakeEvents {
  static open: FakeEvents[] = [];
  onerror: (() => void) | null = null;
  private listeners: Record<string, ((e: MessageEvent) => void)[]> = {};
  constructor(readonly url: string) {
    FakeEvents.open.push(this);
  }
  addEventListener(type: string, listener: (e: MessageEvent) => void) {
    (this.listeners[type] ??= []).push(listener);
  }
  close() {}
  send(type: string, data: unknown) {
    this.listeners[type]?.forEach((l) => l(new MessageEvent(type, { data: JSON.stringify(data) })));
  }
}

beforeEach(() => {
  FakeEvents.open = [];
  vi.stubGlobal('EventSource', FakeEvents);
});

test('the address decides the screen, and Back returns to the last one', async () => {
  fakeServer({ 'GET /api/jobs': () => ({ body: [] }) });
  window.history.replaceState(null, '', '/#/settings');
  render(<App />);
  expect(await screen.findByRole('heading', { name: 'Settings' })).toBeTruthy();

  await userEvent.click(screen.getAllByRole('button', { name: /^Queue/ })[0]);
  expect(window.location.hash).toBe('#/queue');
  act(() => window.history.back());
  expect(await screen.findByRole('heading', { name: 'Settings' })).toBeTruthy();
});

test('a job that finishes appears under the bell, and reading it clears the mark', async () => {
  let state = 'running';
  fakeServer({
    'GET /api/jobs': () => ({ body: [serverJob('j1', { state })] }),
    'GET /api/jobs/j1': () => ({ body: serverJob('j1', { state, progress: 100 }) }),
  });
  window.history.replaceState(null, '', '/#/queue');
  render(<App />);
  await waitFor(() => expect(FakeEvents.open.length).toBeGreaterThan(0));

  state = 'completed';
  act(() => FakeEvents.open.forEach((e) => e.send('snapshot', serverJob('j1', { state, progress: 100 }))));

  await userEvent.click(await screen.findByRole('button', { name: 'Notifications, 1 unread' }));
  expect(screen.getByText('Finished. The files are ready.')).toBeTruthy();
  await userEvent.keyboard('{Escape}');
  expect(screen.getByRole('button', { name: 'Notifications' })).toBeTruthy();
});

test('batch links: made while there is room, kept when the server is full, dropped when removed from YouTube', async () => {
  const jobs: unknown[] = [];
  const server = fakeServer({
    'GET /api/jobs': () => ({ body: jobs }),
    'POST /api/inspect': (body) =>
      body.url.endsWith('X')
        ? { status: 422, body: { code: 'unavailable', message: 'This video is unavailable or has been removed.' } }
        : { body: { ...inspected('video', [video('AAAAAAAAAAA', 'Loops')]), url: body.url } },
    'POST /api/jobs': () => {
      if (jobs.length === 1) return { status: 429, body: { code: 'limit_reached', message: 'Three jobs are unfinished.' } };
      const job = serverJob('j1');
      jobs.push(job);
      return { status: 201, body: job };
    },
  });
  window.history.replaceState(null, '', '/#/download');
  const user = userEvent.setup();
  render(<App />);
  await user.click(await screen.findByRole('button', { name: 'Several links' }));
  await user.click(screen.getByRole('textbox', { name: /one per line/ }));
  await user.paste('https://youtu.be/aaaaaaaaaa1\nhttps://youtu.be/aaaaaaaaaaX\nhttps://youtu.be/aaaaaaaaaa3');
  await user.click(screen.getAllByRole('button', { name: 'Add 3 links to queue' })[0]);

  expect(await screen.findByText('Three jobs are unfinished.')).toBeTruthy();
  expect(screen.getByText('1 link waiting')).toBeTruthy();
  expect(screen.getByRole('button', { name: 'Remove https://youtu.be/aaaaaaaaaa3' })).toBeTruthy();
  expect(screen.getByText('This video is unavailable or has been removed.')).toBeTruthy();
  expect(server.to('POST /api/jobs').map((b) => b.url)).toEqual([
    'https://youtu.be/aaaaaaaaaa1', 'https://youtu.be/aaaaaaaaaa3',
  ]);
});
