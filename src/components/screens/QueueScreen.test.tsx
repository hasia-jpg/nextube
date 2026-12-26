import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, test, vi } from 'vitest';
import type { JobState, QueueJob } from '../../types/nextube';
import { QueueScreen } from './QueueScreen';

function job(state: JobState, over: Partial<QueueJob> = {}): QueueJob {
  return {
    id: 'j1', title: 'Loops', sourceType: 'Video', sourceUrl: '', formatLabel: '1080p', progress: 40, speed: '', eta: '',
    state, logs: [], createdAt: 'Just now', thumbnail: '', ...over,
  };
}

function show(jobs: QueueJob[], waiting = {}) {
  const props = {
    onJobAction: vi.fn(), onDeleteJob: vi.fn(), onNavigate: vi.fn(),
    waiting: { links: [], note: '', remove: vi.fn(), clear: vi.fn(), ...waiting },
  };
  render(<QueueScreen jobs={jobs} {...props} />);
  return { ...props, user: userEvent.setup() };
}

test.each([
  ['running', 'Pause', 'pause'],
  ['paused', 'Resume', 'resume'],
  ['failed', 'Retry', 'retry'],
] as const)('a %s job offers %s', async (state, label, action) => {
  const { onJobAction, user } = show([job(state)]);
  await user.click(screen.getByRole('button', { name: label }));
  expect(onJobAction).toHaveBeenCalledWith('j1', action);
});

test('files are offered only when the job is completed', () => {
  show([job('running')]);
  expect(screen.queryByRole('button', { name: 'Files' })).toBeNull();
});

test('a failed job says why and what to do', () => {
  show([job('failed', { failureReason: 'This video is private.', failureFix: 'Add cookies.' })]);
  expect(screen.getByText('This video is private.')).toBeTruthy();
  expect(screen.getByText('Fix: Add cookies.')).toBeTruthy();
});

test('waiting links show the reason and can be removed', async () => {
  const links = [{ id: 'w1', url: 'https://youtu.be/AAAAAAAAAAA', settings: {} }];
  const { waiting, user } = show([], { links, note: 'Please wait a moment.' });
  expect(screen.getByText('1 link waiting')).toBeTruthy();
  expect(screen.getByText('Please wait a moment.')).toBeTruthy();
  await user.click(screen.getByRole('button', { name: 'Remove https://youtu.be/AAAAAAAAAAA' }));
  expect(waiting.remove).toHaveBeenCalledWith('w1');
});
