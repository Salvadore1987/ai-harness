import { defineConfig } from '@playwright/test';

/** Screenshots for docs/manuals: `../docs/manuals/build.sh` runs it, `npm run e2e` does not. */
export default defineConfig({
  testDir: 'e2e/docs',
  testMatch: '**/*.docs.ts',
  workers: 1,
  timeout: 300_000,
  expect: { timeout: 30_000 },
  reporter: [['list']],
  outputDir: 'test-results',
});
