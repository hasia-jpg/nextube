import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, test, vi } from 'vitest';
import { mapJob } from '../../lib/jobs';
import { fakeServer, serverJob } from '../../test/fakeServer';
import { DashboardScreen } from './DashboardScreen';

const READY = {
  ytDlpReady: true, ytDlpVersion: '2026.12.12', ffmpegReady: true, ffmpegVersion: '8.1',
  denoReady: false, denoVersion: null, tesseractReady: true, tesseractVersion: '5.3', maxUploadBytes: 0,
};

function start(...jobs: ReturnType<typeof serverJob>[]) {
  fakeServer({ 'GET /api/system/status': () => ({ body: READY }) });
  const onNavigate = vi.fn();
  render(<DashboardScreen jobs={jobs.map((j) => mapJob(j))} onNavigate={onNavigate} />);
  return onNavigate;
}

test('the tool badges tell which tool is missing', async () => {
  start();
  expect(await screen.findByText('yt-dlp 2026.12.12')).toBeTruthy();
  expect(screen.getByText('Deno missing')).toBeTruthy();
});

test('jobs are counted by what they need from you', () => {
  start(
    serverJob('a'),
    serverJob('b', { state: 'paused' }),
    serverJob('c', { state: 'completed' }),
    serverJob('d', { state: 'failed' }),
  );
  const count = (label: string) => screen.getByText(label, { selector: 'span' }).nextSibling?.textContent;
  expect(count('Active')).toBe('2');
  expect(count('Ready to download')).toBe('1');
  expect(count('Failed')).toBe('1');
});

test('a waiting job shows no empty speed or time', () => {
  start(serverJob('a', { state: 'queued', speed: '', eta: '' }), serverJob('b', { speed: '2 MB/s', eta: '0:30' }));
  expect(screen.getByText('1080p')).toBeTruthy();
  expect(screen.getByText('1080p · 2 MB/s · ETA 0:30')).toBeTruthy();
});

test('an empty dashboard does not claim that jobs were completed', () => {
  start();
  expect(screen.getByText('Nothing is running')).toBeTruthy();
});

test('the shortcuts open their screens', async () => {
  const onNavigate = start(serverJob('c', { state: 'completed' }));
  await userEvent.click(screen.getByRole('button', { name: /Extract Code/ }));
  await userEvent.click(screen.getByRole('button', { name: /Job c/ }));
  expect(onNavigate.mock.calls).toEqual([['code-extractor'], ['queue']]);
});
