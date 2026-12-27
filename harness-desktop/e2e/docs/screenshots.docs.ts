// Screenshots for the user manuals in docs/manuals: not a test. Run by docs/manuals/build.sh
// through playwright.docs.config.ts; `npm run e2e` does not pick it up.
import { execFileSync } from 'node:child_process';
import { mkdir, readFile, realpath, writeFile } from 'node:fs/promises';
import type { Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import { homedir, tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { _electron, expect, test, type ElectronApplication, type Page } from '@playwright/test';
import { HARNESS_BIN } from '../app';

const SOURCES = resolve(__dirname, '../../../docs/manuals/src');
const WORK = process.env['HARNESS_DOCS_WORK'] ?? join(tmpdir(), 'harness-manuals');
const SHOTS = join(WORK, 'shots');
const APP_DIR = resolve(__dirname, '../..');

interface Running {
  app: ElectronApplication;
  page: Page;
  /** Port of the demo model; it also serves an OpenAI-compatible `/v1`. */
  port: number;
  close: () => Promise<void>;
}

interface DemoOllama {
  startDemoOllama: () => Promise<Server>;
}

async function start(base: string, binary = HARNESS_BIN): Promise<Running> {
  const demo = (await import(join(SOURCES, 'demo-ollama.mjs'))) as DemoOllama;
  const server = await demo.startDemoOllama();
  const port = (server.address() as AddressInfo).port;
  const userData = join(base, 'user-data');
  const calc = join(base, 'calc');
  await mkdir(userData, { recursive: true });
  await writeFile(
    join(userData, 'harness-desktop.json'),
    JSON.stringify({ version: 1, projects: [{ path: calc, name: 'calc' }], activeProject: calc }),
  );
  const app = await _electron.launch({
    args: [APP_DIR],
    env: {
      ...process.env,
      HARNESS_BIN: binary,
      HARNESS_HOME: join(base, 'home'),
      HARNESS_OLLAMA_BASE_URL: `http://127.0.0.1:${port}`,
      HARNESS_PROVIDER: 'ollama',
      HARNESS_MODEL: 'qwen3.5:27b',
      ANTHROPIC_API_KEY: '',
      HARNESS_DESKTOP_USER_DATA: userData,
      HARNESS_DESKTOP_LOGIN_SHELL: '0',
      HARNESS_MASTER_KEY_STORE: 'file',
      // The demo claude of the fixture, found by «Найти» as an installed one would be.
      PATH: `${join(base, 'bin')}:${process.env['PATH'] ?? ''}`,
    },
  });
  const page = await app.firstWindow();
  await app.evaluate(({ BrowserWindow }) => {
    const window = BrowserWindow.getAllWindows()[0];
    window?.setSize(1440, 900);
    window?.center();
  });
  // Harness shows real paths, so the fixture folders are masked by their real paths.
  const replacements = [
    [await realpath(calc), '~/projects/calc'],
    [await realpath(join(base, 'home')), '~/.harness'],
    [await realpath(join(base, 'bin')), '~/.local/bin'],
    [await realpath(join(base, 'handbook')), '~/Documents/handbook'],
    [homedir(), '~'],
    // The demo model's random port reads as the usual address of LM Studio.
    [`http://127.0.0.1:${String(port)}`, 'http://localhost:1234'],
  ];
  // Evaluated over the debugging protocol: the app's CSP forbids injected script tags.
  const mask = await readFile(join(SOURCES, 'mask-paths.js'), 'utf-8');
  await page.evaluate(`${mask}\nwindow.maskPaths(${JSON.stringify(replacements)});`);
  return {
    app,
    page,
    port,
    close: async () => {
      await app.close();
      server.close();
    },
  };
}

const shot = (page: Page, name: string) => page.screenshot({ path: join(SHOTS, `${name}.png`) });

/** Sends a message, allows `questions` calls and waits until the answer matching `done` is complete. */
async function send(page: Page, text: string, done: RegExp, questions = 0): Promise<void> {
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });
  await message.fill(text);
  await message.press('Enter');
  await allow(page, questions);
  await expect(page.getByText(done).last()).toBeVisible({ timeout: 30_000 });
  await expect(page.getByRole('button', { name: 'Отправить' })).toBeVisible();
  await page.waitForTimeout(400);
}

/** Answers the next `questions` approval cards with «Разрешить». */
async function allow(page: Page, questions: number): Promise<void> {
  for (let i = 0; i < questions; i++) {
    await page.getByRole('button', { name: 'Разрешить', exact: true }).click();
  }
}

test('manual screenshots', async () => {
  test.setTimeout(300_000);
  await mkdir(SHOTS, { recursive: true });
  const base = join(WORK, 'desk-fx');
  execFileSync(join(SOURCES, 'setup-fixture.sh'), [base]);
  const { app, page, port, close } = await start(base);
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  const panel = page.getByRole('complementary', { name: 'Панель сессии' });
  // The app opens on the welcome screen; a session starts from its card.
  await expect(page.getByRole('heading', { name: 'Добро пожаловать в Harness' })).toBeVisible({
    timeout: 30_000,
  });
  await page.waitForTimeout(1500);
  await shot(page, '01-start');
  await page
    .getByRole('main')
    .getByRole('button', { name: /^Сессия в проекте/ })
    .click();
  await expect(message).toBeEnabled({ timeout: 30_000 });

  // Chat without a project
  await page.getByRole('button', { name: 'Новый чат' }).click();
  await send(page, '/remember Отвечай по-русски и кратко', /Запомнено/);
  await send(page, '/clear', /./);
  await send(page, 'Чем record отличается от обычного class в Java?', /Используйте record/);
  await page.getByRole('article').last().getByRole('button', { name: 'Размышления' }).click();
  await page.waitForTimeout(300);
  await shot(page, '02-chat');

  // Project session: /init
  await page.getByRole('button', { name: 'Новая сессия в calc' }).click();
  await send(page, '/init', /Записал/, 1);
  await shot(page, '03-init');
  await panel.screenshot({ path: join(SHOTS, '04-context.png') });

  // Agent turn and the file preview
  await page.getByRole('button', { name: 'Новая сессия в calc' }).click();
  await message.fill('Исправь деление на ноль в Calc, опиши изменение и проверь сборку');
  await message.press('Enter');
  await expect(page.getByRole('region', { name: 'Разрешить «Правка файлов»?' })).toBeVisible();
  await page.waitForTimeout(400);
  await shot(page, '25-approval');
  await allow(page, 3);
  await expect(page.getByText(/Готово:/)).toBeVisible();
  await expect(page.getByRole('button', { name: 'Отправить' })).toBeVisible();
  await page.waitForTimeout(400);
  await page
    .getByRole('button', { name: /Выполнение команд/ })
    .first()
    .click();
  await page.waitForTimeout(300);
  await panel.getByRole('tab', { name: /^Файлы/ }).click();
  await shot(page, '05-agent');
  await panel
    .getByRole('button', { name: /Calc\.java/ })
    .first()
    .click();
  await page.waitForTimeout(500);
  await panel.getByRole('tab', { name: /Изменения/ }).click();
  await page.waitForTimeout(300);
  await shot(page, '06-preview-diff');
  await panel.getByRole('button', { name: 'Назад к списку' }).click();

  // A plan waits for approval; stopping the turn takes the question away
  await page.getByRole('button', { name: 'Новая сессия в calc' }).click();
  await page.waitForTimeout(400);
  await message.fill('/mode plan');
  await message.press('Enter');
  await expect(page.getByRole('button', { name: 'Режим' })).toHaveText('Сначала план');
  await message.fill('Спланируй проверку делителя в Calc');
  await message.press('Enter');
  await expect(page.getByRole('region', { name: 'Выполнить план?' })).toBeVisible();
  await page.waitForTimeout(400);
  await shot(page, '26-plan');
  await page.getByRole('button', { name: 'Остановить ход' }).click();
  await expect(page.getByText('Ход остановлен')).toBeVisible();

  // Memory, skill, MCP
  await page.getByRole('button', { name: 'Новая сессия в calc' }).click();
  await send(
    page,
    'Запомни, что тесты запускаются через ./gradlew test',
    /Запомнил для этого проекта/,
  );
  await send(page, 'Напиши сообщение коммита для последних изменений', /reject division by zero/);
  await page
    .getByRole('button', { name: /commit-message/ })
    .first()
    .click();
  await page.waitForTimeout(300);
  await shot(page, '07-memory-skill');
  await send(page, 'Сколько времени в Москве?', /по Москве/, 1);
  await shot(page, '08-mcp');
  await panel.getByRole('tab', { name: 'Инструменты' }).click();
  await panel.screenshot({ path: join(SHOTS, '09-panel-tools.png') });

  // Slash menu and palette
  await message.fill('/');
  await page.waitForTimeout(600);
  await shot(page, '10-slash-menu');
  await message.fill('/co');
  await page.waitForTimeout(400);
  await shot(page, '11-slash-skills');
  await message.fill('');
  await page.keyboard.press('Meta+K');
  await page.waitForTimeout(600);
  await shot(page, '12-palette');
  await page.keyboard.press('Escape');

  // Settings
  await page.getByRole('button', { name: 'Настройки' }).click();
  const settings = page.getByRole('dialog', { name: 'Настройки' });
  await page.waitForTimeout(400);
  await shot(page, '13-settings');
  await settings.getByRole('tab', { name: 'Память' }).click();
  await page.waitForTimeout(500);
  await shot(page, '14-settings-memory');
  await settings.getByRole('tab', { name: 'Навыки' }).click();
  await page.waitForTimeout(500);
  await shot(page, '15-settings-skills');
  await settings.getByRole('tab', { name: 'Провайдеры' }).click();
  await settings.getByRole('button', { name: 'Добавить' }).click();
  await settings.getByRole('button', { name: /^Свой OpenAI-совместимый/ }).click();
  const form = settings.getByRole('form', { name: 'Новый провайдер' });
  await form.getByLabel('Идентификатор').fill('lmstudio');
  await form.getByLabel('Название').fill('LM Studio');
  await form.getByLabel('Адрес API').fill(`http://127.0.0.1:${String(port)}/v1`);
  await form.getByLabel('Модель по умолчанию').fill('qwen3.5:27b');
  await form.getByRole('button', { name: 'Проверить подключение' }).click();
  await expect(form.getByRole('status')).toContainText('Подключение работает');
  await page.waitForTimeout(300);
  await shot(page, '21-provider-form');
  await form.getByRole('button', { name: 'Сохранить' }).click();
  await expect(settings.getByRole('listitem', { name: 'LM Studio' })).toBeVisible();
  await page.waitForTimeout(500);
  await shot(page, '20-settings-providers');
  await settings.getByRole('button', { name: 'Добавить' }).click();
  await settings.getByRole('button', { name: /^Claude Code/ }).click();
  const claudeForm = settings.getByRole('form', { name: 'Новый провайдер' });
  await claudeForm.getByLabel('Модель по умолчанию').fill('sonnet');
  await claudeForm.getByRole('button', { name: 'Найти' }).click();
  await expect(claudeForm.getByRole('status', { name: 'claude' })).toContainText('Claude Code');
  await page.waitForTimeout(300);
  await shot(page, '22-claude-code-form');
  await settings.getByRole('button', { name: 'К списку' }).click();
  await page.keyboard.press('Escape');

  // Knowledge base: a folder outside the project, a question about it, the found file
  const handbook = await realpath(join(base, 'handbook'));
  await app.evaluate(({ dialog }, folder) => {
    dialog.showOpenDialog = () => Promise.resolve({ canceled: false, filePaths: [folder] });
  }, handbook);
  await page.getByRole('button', { name: 'Настройки' }).click();
  await settings.getByRole('tab', { name: 'База знаний' }).click();
  const group = settings.getByRole('region', { name: 'База знаний: Общие' });
  await group.getByRole('textbox', { name: 'Новая коллекция: Общие' }).fill('handbook');
  await group.getByRole('button', { name: 'Создать коллекцию: Общие' }).click();
  const collection = group.getByRole('listitem', { name: 'handbook', exact: true });
  await collection.getByRole('button', { name: 'Папка…' }).click();
  await expect(collection).toContainText('документов: 2');
  await page.waitForTimeout(300);
  await shot(page, '23-settings-knowledge');
  await page.keyboard.press('Escape');
  await page.getByRole('button', { name: 'Новая сессия в calc' }).click();
  await send(page, 'Как у нас выпускают релиз?', /По вашему справочнику/);
  await page
    .getByRole('list', { name: 'Источники' })
    .getByRole('button', { name: /release\.md/ })
    .first()
    .click();
  await expect(panel.getByText(/дежурный по четвергам/)).toBeVisible();
  await page.waitForTimeout(300);
  await shot(page, '24-knowledge-answer');
  await panel.getByRole('button', { name: 'Назад к списку' }).click();

  // Export
  await page.getByRole('button', { name: 'Экспорт сессии' }).click();
  await page.waitForTimeout(400);
  await shot(page, '16-export');
  await page.keyboard.press('Escape');

  // Sidebar menus
  await page.getByRole('button', { name: 'Действия с проектом calc' }).click();
  await page.waitForTimeout(300);
  await shot(page, '17-project-menu');
  await page.keyboard.press('Escape');
  await page
    .getByRole('button', { name: /^Действия с сессией/ })
    .first()
    .click();
  await page.waitForTimeout(300);
  await shot(page, '18-session-menu');
  await page.keyboard.press('Escape');

  // Сценарии: the list, the editor, the start, a decision and a finished run
  await page.getByRole('button', { name: 'Сценарии' }).click();
  const flows = page.getByRole('main', { name: 'Сценарии' });
  await expect(flows.getByRole('button', { name: /^feature/ })).toBeVisible();
  await page.waitForTimeout(300);
  await shot(page, '27-workflows');
  await flows.getByRole('button', { name: /^feature/ }).click();
  await flows
    .getByLabel('Граф сценария')
    .getByRole('button', { name: /^code(:|$)/ })
    .press('Enter');
  await expect(flows.getByText('Проблем нет, можно запускать')).toBeVisible();
  await page.waitForTimeout(500);
  await shot(page, '28-workflow-editor');
  await flows.getByRole('button', { name: 'Запустить', exact: true }).click();
  const launch = page.getByRole('dialog', { name: 'Запустить feature' });
  await launch.getByRole('textbox', { name: 'Задача' }).fill('Проверка делителя в Calc');
  await page.waitForTimeout(300);
  await shot(page, '29-workflow-launch');
  await launch.getByRole('button', { name: 'Запустить', exact: true }).click();
  await expect(flows.getByRole('status')).toHaveText(/^Ждёт вашего решения/, {
    timeout: 30_000,
  });
  await flows
    .getByRole('textbox', { name: 'Комментарий (необязательно)' })
    .fill('Тест назови по схеме AAA');
  await page.waitForTimeout(300);
  await shot(page, '30-workflow-decision');
  await flows.getByRole('button', { name: 'approved' }).click();
  await expect(flows.getByRole('status')).toHaveText('Готово', { timeout: 30_000 });
  await flows
    .getByLabel('Граф запуска')
    .getByRole('button', { name: /^code:/ })
    .press('Enter');
  await page.waitForTimeout(500);
  await shot(page, '31-workflow-run');

  // Agents: the list, the form, two agents at work and an agent created by the model
  await page.getByRole('button', { name: 'Агенты', exact: true }).click();
  const agents = page.getByRole('main', { name: 'Агенты' });
  await expect(agents.getByRole('button', { name: /^java-reviewer/ })).toBeVisible();
  await page.waitForTimeout(300);
  await shot(page, '32-agents');
  await agents.getByRole('button', { name: /^java-reviewer/ }).click();
  await expect(agents.getByRole('form', { name: 'Агент' })).toBeVisible();
  await page.waitForTimeout(500);
  await shot(page, '33-agent-form');
  await agents.getByRole('button', { name: 'Назад' }).click();
  await page.getByRole('button', { name: 'Новая сессия в calc' }).click();
  await send(
    page,
    'Пусть java-reviewer проверит Calc.java, а researcher найдёт, где он используется',
    /Итог двух агентов/,
  );
  await page.getByRole('button', { name: /^Агент java-reviewer/ }).click();
  await page.waitForTimeout(400);
  await shot(page, '34-agent-cards');
  await message.fill('Создай агента test-writer: он пишет тесты по AAA');
  await message.press('Enter');
  await expect(page.getByRole('region', { name: 'Разрешить «Создание агента»?' })).toBeVisible();
  await page.waitForTimeout(400);
  await shot(page, '35-agent-create');
  await allow(page, 1);
  await expect(page.getByText(/Агент test-writer создан/)).toBeVisible();
  await close();

  // Error screen
  const crashBase = join(WORK, 'desk-fx-crash');
  execFileSync(join(SOURCES, 'setup-fixture.sh'), [crashBase]);
  const crashed = await start(crashBase, '/nonexistent/harness');
  await expect(
    crashed.page.getByRole('alert').filter({ hasText: 'Harness остановился' }),
  ).toBeVisible({ timeout: 30_000 });
  await crashed.page.waitForTimeout(500);
  await shot(crashed.page, '19-crash');
  await crashed.close();
});
