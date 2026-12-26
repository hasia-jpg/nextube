import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

/** Screen tests (`pnpm test`). Kept apart from vite.config.ts, whose Figma Make plugins they do not need. */
export default defineConfig({
  plugins: [react()],
  test: {
    environment: 'jsdom',
    include: ['src/**/*.test.tsx'],
    setupFiles: ['src/test/setup.ts'],
    unstubGlobals: true,
  },
});
