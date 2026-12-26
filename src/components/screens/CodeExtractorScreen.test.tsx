import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, test, vi } from 'vitest';
import { fakeServer, inspected, video } from '../../test/fakeServer';
import { CodeExtractorScreen } from './CodeExtractorScreen';

const LINK = 'https://youtu.be/AAAAAAAAAAA';

function start(reply: { status?: number; body: unknown }, tesseractReady = true) {
  fakeServer({ 'POST /api/inspect': () => reply, 'GET /api/system/status': () => ({ body: { tesseractReady } }) });
  const onAddToQueue = vi.fn(async (_payload: unknown) => {});
  render(<CodeExtractorScreen url={LINK} onUrlChange={() => {}} onAddToQueue={onAddToQueue} />);
  return { onAddToQueue, user: userEvent.setup() };
}

const course = { body: inspected('playlist', [video('a', 'Classes'), video('b', 'Loops')]) };

test('a code job holds the ticked videos and the chosen options', async () => {
  const { onAddToQueue, user } = start(course);
  await user.click(await screen.findByRole('checkbox', { name: /Classes/ }, { timeout: 3000 }));
  await user.click(screen.getByRole('button', { name: 'Python' }));
  await user.click(screen.getByRole('switch', { name: /Look in comments too/ }));
  await user.click(screen.getByRole('switch', { name: /Download linked GitHub repositories/ }));
  await user.click(screen.getByRole('button', { name: 'Advanced' }));
  const minLines = screen.getByRole('spinbutton', { name: 'Min. code lines' });
  await user.clear(minLines);
  await user.type(minLines, '5');
  await user.click(screen.getByRole('button', { name: 'Add to queue (1)' }));

  expect(onAddToQueue).toHaveBeenCalledTimes(1);
  expect(onAddToQueue.mock.calls[0][0]).toMatchObject({
    type: 'code',
    videoIds: ['b'],
    videoTitles: ['Loops'],
    code: { language: 'python', searchComments: false, wrapInClass: true, downloadRepos: true, minCodeLines: 5 },
  });
});

test('repositories are only downloaded when asked, and an emptied number is left to the server', async () => {
  const { onAddToQueue, user } = start(course);
  await screen.findByRole('button', { name: 'Add to queue (2)' }, { timeout: 3000 });
  await user.click(screen.getByRole('button', { name: 'Advanced' }));
  await user.clear(screen.getByRole('spinbutton', { name: 'Retries' }));
  await user.click(screen.getByRole('button', { name: 'Add to queue (2)' }));
  const { code } = onAddToQueue.mock.calls[0][0] as { code: object };
  expect(code).not.toHaveProperty('downloadRepos');
  expect(code).not.toHaveProperty('retries');
});

test('the picture is only read when asked, with a warning, and for a few videos at a time', async () => {
  const many = Array.from({ length: 11 }, (_, i) => video(`v${i}`, `Part ${i}`));
  const { onAddToQueue, user } = start({ body: inspected('playlist', many) });
  const add = await screen.findByRole('button', { name: 'Add to queue (11)' }, { timeout: 3000 });
  const toggle = await screen.findByRole('switch', { name: /Read the picture .*Beta.*expect mistakes/ });
  expect(toggle.getAttribute('aria-checked')).toBe('false');
  await user.click(toggle);
  expect((await screen.findByRole('alert')).textContent).toContain('at most 10 videos');
  expect(add).toHaveProperty('disabled', true);
  await user.click(screen.getByRole('checkbox', { name: /Part 3/ }));
  expect(screen.queryByRole('alert')).toBeNull();
  await user.click(screen.getByRole('button', { name: 'Add to queue (10)' }));
  expect(onAddToQueue.mock.calls[0][0]).toMatchObject({ code: { readScreen: true } });
});

test('a server without Tesseract says so instead of offering to read the picture', async () => {
  start(course, false);
  expect(await screen.findByText(/This server cannot read pictures/, {}, { timeout: 3000 })).toBeTruthy();
  expect(screen.queryByRole('switch', { name: /Read the picture/ })).toBeNull();
});

test('a link that cannot be read says why, and nothing can be added', async () => {
  start({ status: 422, body: { code: 'video_unavailable', message: 'This video is private.' } });
  expect((await screen.findByRole('alert', {}, { timeout: 3000 })).textContent).toContain('This video is private.');
  expect(screen.getByRole('button', { name: 'Add to queue (0)' })).toHaveProperty('disabled', true);
});
