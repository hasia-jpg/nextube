import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, test, vi } from 'vitest';
import { fakeServer, inspected, video } from '../../test/fakeServer';
import { TranscriptsScreen } from './TranscriptsScreen';

test('a transcript job is made for the videos of the link', async () => {
  fakeServer({ 'POST /api/inspect': () => ({ body: inspected('video', [video('AAAAAAAAAAA', 'Loops')]) }) });
  const onAddToQueue = vi.fn(async () => {});
  render(<TranscriptsScreen url="https://youtu.be/AAAAAAAAAAA" onUrlChange={() => {}} onAddToQueue={onAddToQueue} />);
  const add = await screen.findByRole('button', { name: 'Add to queue (1)' }, { timeout: 3000 });
  await userEvent.click(add);
  expect(onAddToQueue).toHaveBeenCalledWith(
    expect.objectContaining({ type: 'transcript', videoIds: ['AAAAAAAAAAA'] }),
  );
});

test('searching shows each match with a link to its moment', async () => {
  fakeServer({
    'GET /api/transcripts/search': (_, url) => ({
      body: url.searchParams.get('q') === 'while loop'
        ? { searched: 3, truncated: false, videos: [{
            jobId: 'j1', videoId: 'AAAAAAAAAAA', title: 'Loops', language: 'en', total: 1,
            matches: [{ seconds: 65, before: 'A ', match: 'While Loop', after: ' repeats.' }],
          }] }
        : { searched: 3, truncated: false, videos: [] },
    }),
  });
  const user = userEvent.setup();
  render(<TranscriptsScreen url="" onUrlChange={() => {}} onAddToQueue={async () => {}} />);
  await user.click(screen.getByRole('button', { name: 'Search yours' }));
  const box = screen.getByRole('searchbox');

  await user.type(box, 'while loop{Enter}');
  expect(await screen.findByText('Found in 1 of 3 transcripts.')).toBeTruthy();
  expect(screen.getByText('While Loop').tagName).toBe('MARK');
  expect(screen.getByRole('link', { name: 'Open the video at 1:05' }).getAttribute('href'))
    .toBe('https://www.youtube.com/watch?v=AAAAAAAAAAA&t=65s');

  await user.clear(box);
  await user.type(box, 'nothing{Enter}');
  expect(await screen.findByText('“nothing” is not in any of your 3 transcripts.')).toBeTruthy();
});
