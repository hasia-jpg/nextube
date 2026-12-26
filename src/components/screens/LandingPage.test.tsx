import { act, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { expect, test, vi } from 'vitest';
import { SAMPLE_PLAYLIST_URL } from '../../data/mockData';
import { LandingPage } from './LandingPage';

function start() {
  const onDetectAndGo = vi.fn();
  const onNavigate = vi.fn();
  function Page() {
    const [url, setUrl] = useState('');
    return (
      <LandingPage theme="dark" onToggleTheme={() => {}} url={url} onUrlChange={setUrl}
        onDetectAndGo={onDetectAndGo} onNavigate={onNavigate} />
    );
  }
  render(<Page />);
  return { onDetectAndGo, onNavigate };
}

const link = () => screen.getByRole('textbox', { name: 'YouTube link' }) as HTMLInputElement;

test('a pasted link goes on to the download screen', async () => {
  const { onDetectAndGo } = start();
  await userEvent.type(link(), 'https://youtu.be/AAAAAAAAAAA{Enter}');
  expect(onDetectAndGo).toHaveBeenCalledWith('https://youtu.be/AAAAAAAAAAA');
});

test('the sample fills in the field and waits for you', async () => {
  const { onDetectAndGo } = start();
  await userEvent.click(screen.getByRole('button', { name: /Scripting for Artists/ }));
  expect(link().value).toBe(SAMPLE_PLAYLIST_URL);
  expect(onDetectAndGo).not.toHaveBeenCalled();
});

test('the headline is one sentence for screen readers, and its animation can be paused', () => {
  vi.useFakeTimers();
  start();
  const heading = screen.getByRole('heading', { level: 1 });
  expect(heading.querySelector('.sr-only')?.textContent).toBe('Download. Transcribe. Extract. Learn.');
  const typed = () => heading.querySelector('[aria-hidden]')?.textContent;
  // Each letter sets the timer for the next one, so step through the time.
  const wait = (ms: number) => { for (let t = 0; t < ms; t += 50) act(() => { vi.advanceTimersByTime(50); }); };

  const before = typed();
  wait(1700);
  expect(typed()).not.toBe(before);

  act(() => screen.getByRole('button', { name: 'Pause the animations' }).click());
  const paused = typed();
  wait(5000);
  expect(typed()).toBe(paused);
  expect(screen.getByRole('button', { name: 'Play the animations' })).toBeTruthy();
});

test('Escape closes the phone menu and returns to its button', async () => {
  start();
  const user = userEvent.setup();
  await user.click(screen.getByRole('button', { name: 'Open menu' }));
  await user.keyboard('{Escape}');
  expect(screen.getByRole('button', { name: 'Open menu' })).toBe(document.activeElement);
});
