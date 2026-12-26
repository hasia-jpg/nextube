import React from 'react';
import { focusMain } from '../../lib/focus';

/** The first stop of the Tab key: jumps over the menu. A button, because the address after # holds the screen. */
export const SkipLink: React.FC = () => (
  <button
    type="button"
    onClick={focusMain}
    className="sr-only focus:not-sr-only focus:fixed focus:left-3 focus:top-3 focus:z-[60] focus:px-4 focus:py-2 focus:rounded-lg focus:bg-[var(--accent-fill)] focus:text-[var(--on-accent)] focus:text-sm focus:font-semibold"
  >
    Skip to content
  </button>
);
