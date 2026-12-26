import type { NavRoute } from '../types/nextube';

/**
 * The screen is kept in the address as "#/queue", so a reload stays where it was, the browser's Back button
 * works and a screen can be bookmarked. The part after # never reaches the server, so any static host will do.
 * The landing page has no hash of its own; its section links ("#features") are left alone.
 */
const APP_ROUTES: readonly NavRoute[] = [
  'dashboard', 'download', 'transcripts', 'code-extractor', 'convert', 'queue', 'settings',
];

/** The design reference page is for developers, so production builds do not have it. */
export function routeFromHash(hash: string, withDesignSystem: boolean): NavRoute {
  const name = hash.startsWith('#/') ? hash.slice(2) : '';
  if (withDesignSystem && name === 'design-system') return 'design-system';
  return APP_ROUTES.find((route) => route === name) ?? 'landing';
}

export function hashForRoute(route: NavRoute): string {
  return route === 'landing' ? '' : `#/${route}`;
}

const TITLES: Partial<Record<NavRoute, string>> = {
  dashboard: 'Dashboard', download: 'Download', transcripts: 'Transcripts', 'code-extractor': 'Code Extractor',
  convert: 'Convert', queue: 'Queue', settings: 'Settings', 'design-system': 'Design System',
};

/** The browser tab's title. Screen readers say it, and it tells several open tabs apart. */
export function titleForRoute(route: NavRoute): string {
  const screen = TITLES[route];
  return screen ? `${screen} · NexTube` : 'NexTube — Download. Transcribe. Extract. Learn.';
}
