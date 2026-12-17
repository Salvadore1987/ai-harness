import { defineConfig } from '@playwright/test';

/** e2e of the built app against the native harness and a fake Ollama: `npm run e2e`. */
export default defineConfig({
  testDir: 'e2e',
  // One Electron app and one harness process at a time.
  workers: 1,
  timeout: 90_000,
  expect: { timeout: 15_000 },
  reporter: [['list']],
  outputDir: 'test-results',
  use: { trace: 'retain-on-failure' },
});
