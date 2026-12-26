import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, test, vi } from 'vitest';
import { fakeServer, inspected, video } from '../../test/fakeServer';
import { DownloadScreen } from './DownloadScreen';

const LINK = 'https://www.youtube.com/watch?v=AAAAAAAAAAA';

function show(url = LINK) {
  const onAddToQueue = vi.fn(async () => {});
  const onAddBatch = vi.fn();
  render(<DownloadScreen url={url} onUrlChange={() => {}} onAddToQueue={onAddToQueue} onAddBatch={onAddBatch} />);
  return { onAddToQueue, onAddBatch, user: userEvent.setup() };
}

test('cover art and tags are separate switches', async () => {
  fakeServer({ 'POST /api/inspect': () => ({ body: inspected('video', [video('AAAAAAAAAAA', 'Loops')]) }) });
  const { onAddToQueue, user } = show();
  await screen.findAllByRole('button', { name: 'Add to queue (1)' }, { timeout: 3000 });

  await user.click(screen.getByRole('switch', { name: 'Embed cover art' }));
  await user.click(screen.getAllByRole('button', { name: 'Add to queue (1)' })[0]);

  expect(onAddToQueue).toHaveBeenCalledWith(
    expect.objectContaining({ options: expect.objectContaining({ embedCover: false, embedTags: true }) }),
  );
});

test('only the ticked videos of a playlist are sent', async () => {
  fakeServer({
    'POST /api/inspect': () => ({
      body: inspected('playlist', [video('AAAAAAAAAAA', 'One'), video('BBBBBBBBBBB', 'Two')]),
    }),
  });
  const { onAddToQueue, user } = show();
  await screen.findAllByRole('button', { name: 'Add to queue (2)' }, { timeout: 3000 });

  await user.click(screen.getByText('Two'));
  await user.click(screen.getAllByRole('button', { name: 'Add to queue (1)' })[0]);

  expect(onAddToQueue).toHaveBeenCalledWith(
    expect.objectContaining({ options: expect.objectContaining({ selectedIds: ['AAAAAAAAAAA'] }) }),
  );
});

test("a link that cannot be read shows the server's reason and cannot be added", async () => {
  fakeServer({
    'POST /api/inspect': () => ({ status: 422, body: { code: 'private', message: 'This video is private.' } }),
  });
  show();
  expect(await screen.findByText('This video is private.', {}, { timeout: 3000 })).toBeTruthy();
  for (const button of screen.getAllByRole('button', { name: /^Add to queue/ })) {
    expect(button).toHaveProperty('disabled', true);
  }
});

test('several links are checked, counted and handed over with the chosen settings', async () => {
  const { onAddBatch, user } = show('');
  await user.click(screen.getByRole('button', { name: 'Several links' }));
  await user.click(screen.getByRole('textbox', { name: /YouTube links, one per line/ }));
  await user.paste('https://youtu.be/AAAAAAAAAAA\nshopping list\nhttps://youtu.be/BBBBBBBBBBB');
  expect(screen.getByText('Not a YouTube link: shopping list')).toBeTruthy();

  await user.click(screen.getByRole('button', { name: 'MP3' }));
  await user.click(screen.getAllByRole('button', { name: 'Add 2 links to queue' })[0]);

  expect(onAddBatch).toHaveBeenCalledWith(
    ['https://youtu.be/AAAAAAAAAAA', 'https://youtu.be/BBBBBBBBBBB'],
    expect.objectContaining({ audioOnly: 'MP3' }),
  );
});
