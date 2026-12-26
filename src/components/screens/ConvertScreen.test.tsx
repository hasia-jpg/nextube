import { act, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { expect, test, vi } from 'vitest';
import { mapJob } from '../../lib/jobs';
import { fakeServer, serverJob } from '../../test/fakeServer';
import { ConvertScreen } from './ConvertScreen';

const file = (name: string) => ({ path: name, name, size: 1024, modifiedAt: '', url: `/api/files/${name}` });

function start(reply: { status?: number; body: unknown }, ...jobs: ReturnType<typeof serverJob>[]) {
  fakeServer({
    'GET /api/jobs/j1/files': () => reply,
    'GET /api/system/status': () => ({ body: { maxUploadBytes: 1000 } }),
  });
  const onAddToQueue = vi.fn(async (_payload: unknown) => {});
  function Page() {
    const [list, setList] = useState(jobs.map((j) => mapJob(j)));
    return <ConvertScreen jobs={list} onAddToQueue={onAddToQueue} onUploaded={(job) => setList([job, ...list])} />;
  }
  render(<Page />);
  return { onAddToQueue, user: userEvent.setup() };
}

const finished = serverJob('j1', { state: 'completed' });

test('only the media files of a finished job are offered, and the ticked ones are converted', async () => {
  const files = { files: [file('one.mp4'), file('two.mp4'), file('notes.txt')], zipUrl: null, totalSize: 3072 };
  const { onAddToQueue, user } = start({ body: files }, finished, serverJob('j2'));
  expect(screen.queryByRole('button', { name: /Job j2/ })).toBeNull(); // still running
  await user.click(screen.getByRole('button', { name: /Job j1/ }));
  await user.click(await screen.findByRole('checkbox', { name: /two\.mp4/ }));
  expect(screen.queryByRole('checkbox', { name: /notes\.txt/ })).toBeNull();
  await user.click(screen.getByRole('button', { name: 'M4A' }));
  await user.click(screen.getByRole('button', { name: '320 kbps' }));
  await user.click(screen.getByRole('button', { name: 'Add to queue (1)' }));
  expect(onAddToQueue.mock.calls[0][0]).toMatchObject({
    type: 'convert', sourceJobId: 'j1', files: ['one.mp4'], convert: { format: 'm4a', audioKbps: 320 },
  });
});

test('WebM warns that it is slow and offers a video quality', async () => {
  const { user } = start({ body: { files: [], zipUrl: null, totalSize: 0 } }, finished);
  expect(screen.queryByText('WebM takes a while')).toBeNull();
  await user.click(screen.getByRole('button', { name: 'WebM' }));
  expect(screen.getByText('WebM takes a while')).toBeTruthy();
  expect(screen.getByRole('group', { name: 'Video quality' })).toBeTruthy();
});

test('files that are gone give a message, not an empty list', async () => {
  const { user } = start({ status: 404, body: { code: 'job_not_found', message: 'This job no longer exists.' } }, finished);
  await user.click(screen.getByRole('button', { name: /Job j1/ }));
  expect((await screen.findByRole('alert')).textContent).toContain('This job no longer exists.');
  expect(screen.getByRole('button', { name: 'Add to queue (0)' })).toHaveProperty('disabled', true);
});

test('without a finished job the screen says what to do first', () => {
  start({ body: {} }, serverJob('j2'));
  expect(screen.getByText(/Nothing to convert yet/)).toBeTruthy();
});

/** Stands in for the browser's upload; the test decides when it moves on. */
class FakeUpload {
  static last: FakeUpload;
  upload: { onprogress?: (e: { loaded: number; total: number }) => void } = {};
  status = 0;
  responseText = '';
  url = '';
  sent?: File;
  onload = () => {};
  onerror = () => {};
  onabort = () => {};
  constructor() {
    FakeUpload.last = this;
  }
  open(_method: string, url: string) {
    this.url = url;
  }
  setRequestHeader() {}
  send(file: File) {
    this.sent = file;
  }
  abort() {
    this.onabort();
  }
  answer(status: number, body: unknown) {
    this.status = status;
    this.responseText = JSON.stringify(body);
    this.onload();
  }
}

const pick = async (user: ReturnType<typeof userEvent.setup>, name: string, size = 10) => {
  vi.stubGlobal('XMLHttpRequest', FakeUpload);
  await user.upload(screen.getByLabelText('File to convert'), new File(['x'.repeat(size)], name));
};

test('a file from this computer shows its progress and is then ready to convert', async () => {
  const { onAddToQueue, user } = start({ body: { files: [file('My talk.mp4')], zipUrl: null, totalSize: 10 } });
  await pick(user, 'My talk.mp4');
  expect(FakeUpload.last.url).toBe('/api/uploads?name=My%20talk.mp4');
  act(() => FakeUpload.last.upload.onprogress?.({ loaded: 4, total: 10 }));
  expect(screen.getByRole('progressbar', { name: 'Uploading My talk.mp4' }).getAttribute('aria-valuenow')).toBe('40');

  await act(async () => FakeUpload.last.answer(201, serverJob('j1', { state: 'completed', title: 'My talk', sourceUrl: '' })));
  await user.click(await screen.findByRole('button', { name: 'Add to queue (1)' }));
  expect(onAddToQueue.mock.calls[0][0]).toMatchObject({ sourceJobId: 'j1', files: ['My talk.mp4'] });
});

test('an upload can be cancelled without an error', async () => {
  const { user } = start({ body: {} });
  await pick(user, 'My talk.mp4');
  await user.click(screen.getByRole('button', { name: 'Cancel upload' }));
  expect(await screen.findByRole('button', { name: 'Upload a file' })).toBeTruthy();
  expect(screen.queryByRole('alert')).toBeNull();
});

test('a file that is too large is refused before it is sent, and a refusal by the server is shown', async () => {
  const { user } = start({ body: {} });
  await act(async () => {}); // the limit has arrived
  const before = FakeUpload.last;
  await pick(user, 'long.mp4', 1001);
  expect(screen.getByRole('alert').textContent).toContain('too large');
  expect(FakeUpload.last).toBe(before);

  await pick(user, 'ok.mp4');
  await act(async () => FakeUpload.last.answer(429, { code: 'limit_reached', message: 'Your storage is full.' }));
  expect(screen.getByRole('alert').textContent).toContain('Your storage is full.');
});
