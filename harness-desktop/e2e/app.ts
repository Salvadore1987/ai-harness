import { mkdir, mkdtemp, realpath, rm, writeFile } from 'node:fs/promises';
import { existsSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { _electron, test as base, type ElectronApplication, type Page } from '@playwright/test';
import { FakeClaude } from './fake-claude';
import { FAKE_MODEL, FakeOllama } from './fake-ollama';
import { FakeOpenAi } from './fake-openai';

const APP_DIR = resolve(__dirname, '..');

/** Native binary the tests run against; `E2E_HARNESS_BIN` overrides it. */
export const HARNESS_BIN =
  process.env['E2E_HARNESS_BIN'] ??
  resolve(APP_DIR, '../harness-bootstrap/build/native/nativeCompile/harness');

export interface AppFixture {
  ollama: FakeOllama;
  /** OpenAI-compatible API for providers the tests add. */
  openai: FakeOpenAi;
  /** A fake `claude` for Claude Code providers the tests add. */
  claude: FakeClaude;
  /** Folder of the project the app opens, with a README in it. */
  project: string;
  /** `HARNESS_HOME` of the harness the app runs; the chats live in its `chats` folder. */
  harnessHome: string;
  /**
   * Starts the app; `binary` replaces the harness binary. The first launch writes the settings:
   * with the project as the active one, or with no projects for `withProject: false`, and starts
   * a session from the welcome screen: in the project, or a chat. Later launches keep what the app
   * saved and stay on the welcome screen, as a restart does.
   */
  launch: (options?: LaunchOptions) => Promise<{ app: ElectronApplication; page: Page }>;
}

export interface LaunchOptions {
  binary?: string;
  withProject?: boolean;
  /** Which welcome card to press; `null` stays on the welcome screen. */
  start?: 'project' | 'chat' | null;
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
  openai: async ({}, use) => {
    const openai = new FakeOpenAi();
    await openai.start();
    await use(openai);
    await openai.stop();
  },

  // eslint-disable-next-line no-empty-pattern
  project: async ({}, use) => {
    const base = await realpath(await mkdtemp(join(tmpdir(), 'harness-e2e-')));
    await use(join(base, 'project'));
    await rm(base, { recursive: true, force: true });
  },

  claude: async ({ project }, use) => {
    await use(await FakeClaude.in(join(resolve(project, '..'), 'fake-claude')));
  },

  harnessHome: async ({ project }, use) => {
    await use(join(resolve(project, '..'), 'harness-home'));
  },

  launch: async ({ ollama, project, harnessHome }, use) => {
    const apps: ElectronApplication[] = [];
    const base = resolve(project, '..');
    await mkdir(project, { recursive: true });
    await writeFile(join(project, 'README.md'), '# Проект для e2e\n');
    const userData = join(base, 'user-data');
    await mkdir(userData, { recursive: true });
    const prefsFile = join(userData, 'harness-desktop.json');

    await use(async (options = {}) => {
      const first = !existsSync(prefsFile);
      const withProject = options.withProject ?? true;
      if (first) {
        await writeFile(
          prefsFile,
          JSON.stringify({
            version: 1,
            projects: withProject ? [{ path: project, name: 'project' }] : [],
            activeProject: withProject ? project : null,
          }),
        );
      }
      const app = await _electron.launch({
        args: [APP_DIR],
        env: {
          ...process.env,
          HARNESS_BIN: options.binary ?? HARNESS_BIN,
          HARNESS_HOME: harnessHome,
          HARNESS_OLLAMA_BASE_URL: ollama.url,
          HARNESS_PROVIDER: 'ollama',
          HARNESS_MODEL: FAKE_MODEL,
          ANTHROPIC_API_KEY: '',
          // Keys of added providers: a master key file in the harness home, not the Keychain.
          HARNESS_MASTER_KEY_STORE: 'file',
          HARNESS_DESKTOP_USER_DATA: userData,
          HARNESS_DESKTOP_LOGIN_SHELL: '0',
        },
      });
      apps.push(app);
      const page = await app.firstWindow();
      const start =
        options.start !== undefined
          ? options.start
          : first
            ? withProject
              ? 'project'
              : 'chat'
            : null;
      if (start !== null) {
        const card = start === 'project' ? /^Сессия в проекте/ : /^Новый чат/;
        await page.getByRole('main').getByRole('button', { name: card }).click({ timeout: 30_000 });
      }
      return { app, page };
    });

    await Promise.all(apps.map((app) => app.close()));
  },
});

export const harnessBuilt = existsSync(HARNESS_BIN);

export { expect } from '@playwright/test';
