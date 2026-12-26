import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, test, vi } from 'vitest';
import App from './App';
import { fakeServer, inspected, serverJob, video } from './test/fakeServer';

// What people who use the keyboard or a screen reader depend on.

beforeEach(() => {
  vi.stubGlobal('EventSource', class { addEventListener() {} close() {} });
});

function start(route: string, handlers: Parameters<typeof fakeServer>[0] = {}) {
  const server = fakeServer({ 'GET /api/jobs': () => ({ body: [] }), ...handlers });
  window.history.replaceState(null, '', `/#/${route}`);
  render(<App />);
  return { server, user: userEvent.setup() };
}

test('the first Tab stop jumps to the content without leaving the screen', async () => {
  const { user } = start('settings');
  await user.tab();
  expect(document.activeElement?.textContent).toBe('Skip to content');
  await user.keyboard('{Enter}');
  expect(document.activeElement?.id).toBe('main');
  expect(window.location.hash).toBe('#/settings');
});

test('opening a screen moves the focus to it, names the tab and marks the menu', async () => {
  const { user } = start('settings');
  await user.click(screen.getAllByRole('button', { name: 'Queue' })[0]);
  expect(document.activeElement?.id).toBe('main');
  expect(document.title).toBe('Queue · NexTube');
  expect(screen.getAllByRole('button', { name: 'Queue' })[0].getAttribute('aria-current')).toBe('page');
});

test('the videos of a playlist can be ticked with the keyboard', async () => {
  const { user } = start('download', {
    'POST /api/inspect': () => ({ body: inspected('playlist', [video('a', 'One'), video('b', 'Two')]) }),
  });
  await user.type(screen.getByRole('textbox', { name: 'YouTube link to download' }), 'https://youtu.be/AAAAAAAAAAA');
  const box = await screen.findByRole('checkbox', { name: 'Two' }, { timeout: 3000 });
  box.focus();
  await user.keyboard(' ');
  expect(box.getAttribute('aria-checked')).toBe('false');
  expect(screen.getByRole('checkbox', { name: 'All videos' }).getAttribute('aria-checked')).toBe('mixed');
});

test('the keyboard stays on the button when Pause becomes Resume', async () => {
  const { user } = start('queue', {
    'GET /api/jobs': () => ({ body: [serverJob('j1')] }),
    'POST /api/jobs/j1/pause': () => ({ body: serverJob('j1', { state: 'paused' }) }),
  });
  (await screen.findByRole('button', { name: 'Pause' })).focus();
  await user.keyboard('{Enter}');
  expect(await screen.findByRole('button', { name: 'Resume' })).toBe(document.activeElement);
});

test('an error message has no time limit', async () => {
  vi.useFakeTimers({ shouldAdvanceTime: true });
  start('settings', { 'GET /api/jobs': () => ({ status: 500, body: { code: 'x', message: 'Broken.' } }) });
  expect(await screen.findByText('Broken.')).toBeTruthy();
  vi.advanceTimersByTime(60_000);
  expect(screen.getByText('Broken.')).toBeTruthy();
});
