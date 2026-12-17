import { mkdir, mkdtemp, realpath, rm, writeFile } from 'node:fs/promises';
import { existsSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { _electron, test as base, type ElectronApplication, type Page } from '@playwright/test';
import { FAKE_MODEL, FakeOllama } from './fake-ollama';

const APP_DIR = resolve(__dirname, '..');

/** Native binary the tests run against; `E2E_HARNESS_BIN` overrides it. */
export const HARNESS_BIN =
  process.env['E2E_HARNESS_BIN'] ??
  resolve(APP_DIR, '../harness-bootstrap/build/native/nativeCompile/harness');

export interface AppFixture {
  ollama: FakeOllama;
  /** Folder of the project the app opens, with a README in it. */
  project: string;
  /** Starts the app; `binary` replaces the harness binary. */
  launch: (options?: { binary?: string }) => Promise<{ app: ElectronApplication; page: Page }>;
}

/**
 * Starts the built app (`out/`) against the real harness and a fake Ollama: harness home,
 * settings and project live in a temporary folder, the login shell is not read.
 */
export const test = base.extend<AppFixture>({
  // Playwright requires object destructuring for fixtures without dependencies.
  // eslint-disable-next-line no-empty-pattern
  ollama: async ({}, use) => {
    const ollama = new FakeOllama();
    await ollama.start();
    await use(ollama);
    await ollama.stop();
  },

  // eslint-disable-next-line no-empty-pattern
  project: async ({}, use) => {
    const base = await realpath(await mkdtemp(join(tmpdir(), 'harness-e2e-')));
    await use(join(base, 'project'));
    await rm(base, { recursive: true, force: true });
  },

  launch: async ({ ollama, project }, use) => {
    const apps: ElectronApplication[] = [];
    const base = resolve(project, '..');
    await mkdir(project, { recursive: true });
    await writeFile(join(project, 'README.md'), '# Проект для e2e\n');
    const userData = join(base, 'user-data');
    await mkdir(userData, { recursive: true });
    await writeFile(
      join(userData, 'harness-desktop.json'),
      JSON.stringify({
        version: 1,
        projects: [{ path: project, name: 'project' }],
        activeProject: project,
      }),
    );

    await use(async (options = {}) => {
      const app = await _electron.launch({
        args: [APP_DIR],
        env: {
          ...process.env,
          HARNESS_BIN: options.binary ?? HARNESS_BIN,
          HARNESS_HOME: join(base, 'harness-home'),
          HARNESS_OLLAMA_BASE_URL: ollama.url,
          HARNESS_PROVIDER: 'ollama',
          HARNESS_MODEL: FAKE_MODEL,
          ANTHROPIC_API_KEY: '',
          HARNESS_DESKTOP_USER_DATA: userData,
          HARNESS_DESKTOP_LOGIN_SHELL: '0',
        },
      });
      apps.push(app);
      const page = await app.firstWindow();
      return { app, page };
    });

    await Promise.all(apps.map((app) => app.close()));
  },
});

export const harnessBuilt = existsSync(HARNESS_BIN);

export { expect } from '@playwright/test';
