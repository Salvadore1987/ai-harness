import { execFile } from 'node:child_process';
import { existsSync } from 'node:fs';
import { mkdir, mkdtemp, readFile, rm, stat, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { promisify } from 'node:util';
import type { Page } from '@playwright/test';
import {
  AGENT_ROLES,
  AGENTS_DONE,
  AGENTS_TRIGGER,
  ANSWER,
  INIT_DONE,
  INIT_RULE,
  NEW_AGENT_ROLE,
  NEW_AGENT_TRIGGER,
  NOTE_DONE,
  NOTE_PATH,
  PLAN_TITLE,
  PLAN_TRIGGER,
  REJECT_TRIGGER,
  SEARCH_DONE,
  SEARCH_TRIGGER,
  THOUGHT,
  type FakeOllama,
  FORK_MESSAGE,
  FORK_TRIGGER,
  FAKE_MODEL,
} from './fake-ollama';
import { OPENAI_ANSWER } from './fake-openai';
import {
  CLAUDE_ANSWER,
  CLAUDE_READ_DONE,
  CLAUDE_READ_TRIGGER,
  CLAUDE_VERSION,
} from './fake-claude';
import { expect, harnessBuilt, HARNESS_BIN, test } from './app';

test.skip(
  !harnessBuilt,
  `Native harness not built at ${HARNESS_BIN}: ./gradlew :harness-bootstrap:nativeCompile`,
);

/** Sends a message and waits until the composer takes the next one. */
async function send(page: Page, text: string): Promise<void> {
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });
  await message.fill(text);
  await message.press('Enter');
  await expect(page.getByRole('button', { name: 'Отправить' })).toBeVisible();
}

/** System message of the latest request to the model. */
function systemPrompt(ollama: FakeOllama): string {
  const first = ollama.chats.at(-1)?.messages?.[0];
  return first?.role === 'system' ? (first.content ?? '') : '';
}

test('opens the project and streams an answer with thinking', async ({ launch, ollama }) => {
  // Arrange
  const { page } = await launch();
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });

  // Act
  await message.fill('Привет');
  await message.press('Enter');

  // Assert
  await expect(page.getByText(ANSWER)).toBeVisible();
  await page.getByRole('article').getByRole('button', { name: 'Размышления' }).click();
  await expect(page.getByText(THOUGHT)).toBeVisible();
  expect(ollama.chats.at(-1)?.messages?.at(-1)?.content).toBe('Привет');
  await expect(page.getByRole('heading', { level: 1 })).not.toHaveText('Новая сессия');
});

test('asks in a project session before it writes a file', async ({ launch, project }) => {
  // Arrange
  const { page } = await launch();
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });
  await expect(page.getByRole('button', { name: 'Режим' })).toHaveText('Вручную');
  const question = page.getByRole('region', { name: 'Разрешить «Запись файлов»?' });

  // Act
  await message.fill('создай заметку');
  await message.press('Enter');
  await expect(question).toContainText('Создано агентом');
  expect(existsSync(join(project, NOTE_PATH))).toBe(false);
  await question.getByRole('button', { name: 'Разрешить', exact: true }).click();
  await expect(question).toBeHidden();

  // Assert
  await expect(page.getByText(NOTE_DONE)).toBeVisible();
  await expect(page.getByRole('button', { name: /Запись файлов/ })).toBeVisible();
  expect(await readFile(join(project, NOTE_PATH), 'utf-8')).toContain('Создано агентом');

  const panel = page.getByRole('complementary', { name: 'Панель сессии' });
  await panel.getByRole('tab', { name: 'Файлы 1' }).click();
  await panel.getByRole('button', { name: /notes\.md/ }).click();
  await expect(panel.getByRole('heading', { name: 'Заметки' })).toBeVisible();
  await expect(panel.getByRole('button', { name: 'Открыть в Finder' })).toBeEnabled();
});

test('a stopped turn takes its question away, and auto mode does not ask', async ({
  launch,
  project,
}) => {
  // Arrange
  const { page } = await launch();
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });
  const question = page.getByRole('region', { name: 'Разрешить «Запись файлов»?' });
  await message.fill('создай заметку');
  await message.press('Enter');
  await expect(question).toBeVisible();

  // Act
  await page.getByRole('button', { name: 'Остановить ход' }).click();
  await expect(page.getByText('Ход остановлен')).toBeVisible();
  await expect(question).toBeHidden();
  const writtenAfterStop = existsSync(join(project, NOTE_PATH));
  await page.getByRole('button', { name: 'Режим' }).click();
  await page.getByRole('option', { name: /^Всё без вопроса/ }).click();
  await expect(page.getByText(/Режим «Всё без вопроса»: модель без вопросов/)).toBeVisible();
  await send(page, 'создай заметку');

  // Assert
  expect(writtenAfterStop).toBe(false);
  await expect(page.getByText(NOTE_DONE)).toBeVisible();
  expect(existsSync(join(project, NOTE_PATH))).toBe(true);
});

test('shows a plan for approval and goes on in the chosen mode', async ({ launch, project }) => {
  // Arrange
  const { page } = await launch();
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });
  await message.fill('/mode plan');
  await message.press('Enter');
  await expect(page.getByRole('button', { name: 'Режим' })).toHaveText('Сначала план');
  const question = page.getByRole('region', { name: 'Выполнить план?' });

  // Act
  await message.fill(PLAN_TRIGGER);
  await message.press('Enter');
  await expect(question.getByRole('heading', { name: PLAN_TITLE })).toBeVisible();
  await question.getByRole('button', { name: 'Выполнять, правки без вопросов' }).click();

  // Assert
  await expect(page.getByText(NOTE_DONE)).toBeVisible();
  await expect(page.getByRole('button', { name: 'Режим' })).toHaveText('Правки без вопроса');
  expect(existsSync(join(project, NOTE_PATH))).toBe(true);
});

test('exports the session to Markdown and to PDF', async ({ launch, project }) => {
  // Arrange
  const { app, page } = await launch();
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });
  await message.fill('Привет');
  await message.press('Enter');
  await expect(page.getByText(ANSWER)).toBeVisible();
  const saveAs = (path: string) =>
    app.evaluate(({ dialog }, file) => {
      dialog.showSaveDialog = () => Promise.resolve({ canceled: false, filePath: file });
    }, path);
  const dialog = page.getByRole('dialog', { name: 'Экспорт сессии' });

  // Act
  await saveAs(join(project, 'session'));
  await page.getByRole('button', { name: 'Экспорт сессии' }).click();
  await dialog.getByRole('button', { name: 'Экспортировать…' }).click();
  await expect(dialog).toBeHidden();
  await saveAs(join(project, 'session.pdf'));
  await page.getByRole('button', { name: 'Экспорт сессии' }).click();
  await dialog.getByRole('radio', { name: /PDF/ }).check();
  await dialog.getByRole('button', { name: 'Экспортировать…' }).click();
  await expect(dialog).toBeHidden();

  // Assert
  const markdown = await readFile(join(project, 'session.md'), 'utf-8');
  expect(markdown).toContain(ANSWER);
  const pdf = await readFile(join(project, 'session.pdf'));
  expect(pdf.subarray(0, 5).toString('latin1')).toBe('%PDF-');
  expect(pdf.length).toBeGreaterThan(1000);
  expect(app.windows()).toHaveLength(1);
});

test('starts a chat without a project: an answer in chat mode, only the chat, agent and memory tools', async ({
  launch,
  ollama,
  harnessHome,
}) => {
  // Arrange
  const { page } = await launch({ withProject: false });
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });

  // Act
  await message.fill('Привет');
  await message.press('Enter');
  await expect(page.getByText(ANSWER)).toBeVisible();
  await message.fill('@READ');

  // Assert
  const tools = (ollama.chats.at(-1)?.tools ?? []).map((tool) => tool.function.name).sort();
  expect(tools).toEqual(['agent_create', 'chat_create', 'memory_forget', 'memory_save']);
  expect((await stat(join(harnessHome, 'chats'))).isDirectory()).toBe(true);
  await expect(page.getByRole('listbox', { name: 'Файлы проекта' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Режим' })).toHaveCount(0);
  const panel = page.getByRole('complementary', { name: 'Панель сессии' });
  await expect(
    panel.getByText('Папка проекта и инструменты доступны в сессиях проекта.'),
  ).toBeVisible();
  await expect(page.getByRole('region', { name: 'Чаты' }).getByText('Привет')).toBeVisible();
});

test('attaches files of any folder to a message of a chat', async ({ launch, ollama }) => {
  // Arrange
  const { app, page } = await launch({ withProject: false });
  const folder = await mkdtemp(join(tmpdir(), 'harness-attach-'));
  const files = ['мои заметки.md', 'extra.txt', 'photo.png'].map((name) => join(folder, name));
  await writeFile(files[0] ?? '', '# План на @неделю');
  await writeFile(files[1] ?? '', 'лишнее');
  await writeFile(files[2] ?? '', Buffer.from([0x89, 0x50, 0x00]));
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });
  await app.evaluate(({ dialog }, filePaths) => {
    dialog.showOpenDialog = () => Promise.resolve({ canceled: false, filePaths });
  }, files);
  const chips = page.getByRole('list', { name: 'Приложенные файлы' });

  // Act
  await page.getByRole('button', { name: 'Приложить файлы', exact: true }).click();
  await expect(chips.getByRole('listitem')).toHaveText(['мои заметки.md', 'extra.txt']);
  await expect(page.getByRole('alert')).toContainText('Не приложено: photo.png');
  await page.getByRole('button', { name: 'Убрать файл extra.txt' }).click();
  await message.fill('Разбери файл');
  await message.press('Enter');
  await expect(page.getByText(ANSWER)).toBeVisible();

  // Assert
  await expect(chips).toHaveCount(1);
  await expect(chips).toHaveText('мои заметки.md');
  expect(ollama.chats.at(-1)?.messages?.at(-1)?.content).toBe(
    'Разбери файл\n\n<file path="мои заметки.md">\n# План на @неделю\n</file>',
  );

  // The stored message looks the same, and its title has no text of the file.
  await page.getByRole('button', { name: 'Новый чат' }).first().click();
  await expect(chips).toHaveCount(0);
  await page
    .getByRole('region', { name: 'Чаты' })
    .getByText('Разбери файл', { exact: true })
    .click();
  await expect(chips).toHaveText('мои заметки.md');
  await expect(page.getByText('План на')).toHaveCount(0);
  await rm(folder, { recursive: true, force: true });
});

test('opens another chat when the model is asked to, and with /fork', async ({
  launch,
  ollama,
}) => {
  // Arrange
  const { page } = await launch({ withProject: false });
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });
  const title = page.getByRole('heading', { level: 1 });
  const chats = page.getByRole('region', { name: 'Чаты' });

  // Act
  await message.fill(FORK_TRIGGER);
  await message.press('Enter');
  await expect(title).toHaveText(FORK_MESSAGE);
  await expect(page.getByText(ANSWER)).toBeVisible();
  const asked = ollama.chats.at(-1)?.messages ?? [];
  await message.fill('/fork Третья тема');
  await message.press('Enter');

  // Assert
  await expect(title).toHaveText('Третья тема');
  await expect(page.getByText(ANSWER)).toBeVisible();
  expect(asked.filter((item) => item.role === 'user').map((item) => item.content)).toEqual([
    FORK_MESSAGE,
  ]);
  for (const name of [FORK_TRIGGER, FORK_MESSAGE, 'Третья тема']) {
    await expect(chats.getByRole('button', { name, exact: true })).toBeVisible();
  }
});

test('starts on the welcome screen without a session, and «Новый чат» opens a chat', async ({
  launch,
}) => {
  // Arrange
  const { page } = await launch({ withProject: false, start: null });
  await expect(page.getByRole('heading', { name: 'Добро пожаловать в Harness' })).toBeVisible({
    timeout: 30_000,
  });
  const draft = page.getByRole('region', { name: 'Чаты' }).getByText('Новый чат', { exact: true });
  const composers = await page.getByRole('combobox', { name: 'Сообщение' }).count();
  const before = await draft.count();

  // Act
  await page
    .getByRole('navigation', { name: 'Действия' })
    .getByRole('button', { name: /^Новый чат/ })
    .click();

  // Assert
  expect([composers, before]).toEqual([0, 0]);
  await expect(draft).toBeVisible();
  await expect(page.getByRole('combobox', { name: 'Сообщение' })).toBeEnabled();
});

test('lists chats and project sessions in their sections and keeps them after a restart', async ({
  launch,
}) => {
  // Arrange
  const first = await launch();
  const message = first.page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });
  await message.fill('Вопрос в проекте');
  await message.press('Enter');
  await expect(first.page.getByText(ANSWER)).toBeVisible();
  await first.page.getByRole('button', { name: 'Новый чат' }).click();
  await expect(first.page.getByRole('heading', { level: 1 })).toHaveText('Новый чат');
  await expect(
    first.page.getByRole('region', { name: 'Чаты' }).getByText('Новый чат', { exact: true }),
  ).toBeVisible();
  await message.fill('Вопрос в чате');
  await message.press('Enter');
  await expect(first.page.getByText(ANSWER)).toBeVisible();

  // Act
  await first.app.close();
  const { page } = await launch();

  // Assert
  const chats = page.getByRole('region', { name: 'Чаты' });
  const projectSessions = page.getByRole('group', { name: 'Сессии project' });
  await expect(chats.getByRole('button', { name: 'Вопрос в чате', exact: true })).toBeVisible({
    timeout: 30_000,
  });
  await expect(chats.getByRole('button', { name: 'Вопрос в проекте', exact: true })).toHaveCount(0);
  await expect(
    projectSessions.getByRole('button', { name: 'Вопрос в проекте', exact: true }),
  ).toBeVisible();
  await expect(
    projectSessions.getByRole('button', { name: 'Вопрос в чате', exact: true }),
  ).toHaveCount(0);
  // A restart opens no session: the welcome offers the latest ones.
  await expect(page.getByRole('heading', { name: 'Добро пожаловать в Harness' })).toBeVisible();
  await expect(page.getByRole('region', { name: 'Продолжить' })).toContainText('Вопрос в чате');
});

test('keeps memory facts in the settings and switches memory off for the session', async ({
  launch,
  harnessHome,
}) => {
  // Arrange
  const { page } = await launch();
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });
  const panel = page.getByRole('complementary', { name: 'Панель сессии' });

  // Act
  await message.fill('/remember Тесты пишем по AAA');
  await message.press('Enter');
  await expect(page.getByText(/^Запомнено \[\w+\]: Тесты пишем по AAA$/)).toBeVisible();
  await page.getByRole('button', { name: 'Настройки' }).click();
  const dialog = page.getByRole('dialog', { name: 'Настройки' });
  await dialog.getByRole('tab', { name: 'Память' }).click();
  const project = dialog.getByRole('region', { name: 'Память: project' });
  await project.getByRole('textbox', { name: 'Новый факт: project' }).fill('Порт 8080');
  await project.getByRole('button', { name: 'Добавить: project' }).click();
  await expect(project.getByText('Порт 8080')).toBeVisible();
  await page.keyboard.press('Escape');
  await panel.getByRole('switch', { name: 'Память' }).click();

  // Assert
  await expect(dialog).toHaveCount(0);
  await expect(page.getByRole('main').getByRole('switch', { name: 'Память' })).toHaveCount(0);
  await expect(panel.getByRole('switch', { name: 'Память' })).toHaveAttribute(
    'aria-checked',
    'false',
  );
  const stored = await readFile(join(harnessHome, 'memory.jsonl'), 'utf-8');
  expect(stored).toContain('Тесты пишем по AAA');
  expect(stored).toContain('Порт 8080');
});

test('indexes a folder, asks about it and opens the found source', async ({
  launch,
  harnessHome,
}) => {
  // Arrange: the folder is outside the project
  const docs = join(harnessHome, '..', 'handbook');
  await mkdir(docs, { recursive: true });
  await writeFile(join(docs, 'ports.md'), '# Порты\n\nСервис слушает порт 7431.\n');
  const { app, page } = await launch();
  await expect(page.getByRole('combobox', { name: 'Сообщение' })).toBeEnabled({ timeout: 30_000 });
  await app.evaluate(({ dialog }, folder) => {
    dialog.showOpenDialog = () => Promise.resolve({ canceled: false, filePaths: [folder] });
  }, docs);

  // Act
  await page.getByRole('button', { name: 'Настройки' }).click();
  const settings = page.getByRole('dialog', { name: 'Настройки' });
  await settings.getByRole('tab', { name: 'База знаний' }).click();
  const group = settings.getByRole('region', { name: 'База знаний: Общие' });
  await group.getByRole('textbox', { name: 'Новая коллекция: Общие' }).fill('handbook');
  await group.getByRole('button', { name: 'Создать коллекцию: Общие' }).click();
  const collection = group.getByRole('listitem', { name: 'handbook', exact: true });
  await collection.getByRole('button', { name: 'Папка…' }).click();
  await expect(collection).toContainText('документов: 1');
  await expect(collection).toContainText(docs);
  await page.keyboard.press('Escape');
  await page.getByRole('button', { name: 'Новая сессия в project' }).click();
  await send(page, `${SEARCH_TRIGGER} порт сервиса`);

  // Assert
  await expect(page.getByText(SEARCH_DONE)).toBeVisible();
  const source = page.getByRole('list', { name: 'Источники' }).getByRole('button');
  await expect(source).toContainText('ports.md');
  await expect(source).toContainText('handbook');
  await source.click();
  const panel = page.getByRole('complementary', { name: 'Панель сессии' });
  await expect(panel.getByText('Сервис слушает порт 7431.')).toBeVisible();
});

test('shows the project rules in the context and calls a project skill from the / menu', async ({
  launch,
  ollama,
  project,
}) => {
  // Arrange
  await mkdir(join(project, '.harness', 'skills', 'review'), { recursive: true });
  await writeFile(join(project, 'INIT.md'), '# Правила\n\nОтвечай кратко.\n');
  await writeFile(
    join(project, '.harness', 'skills', 'review', 'SKILL.md'),
    '---\nname: review\ndescription: Ревью изменений проекта\n---\nПроверь стиль кода по чек-листу.\n',
  );
  const { page } = await launch();
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });
  const panel = page.getByRole('complementary', { name: 'Панель сессии' });

  // Act
  await message.fill('/rev');
  const menu = page.getByRole('listbox', { name: 'Команды и навыки' });
  await menu.getByRole('option', { name: /\/review.*Ревью изменений проекта/ }).click();
  await message.pressSequentially('src/main');
  await message.press('Enter');

  // Assert
  await expect(panel.getByText('Правила проекта')).toBeVisible();
  await expect(
    panel.getByRole('button', { name: `Открыть файл ${join(project, 'INIT.md')}` }),
  ).toBeVisible();
  // The call shows in several places of the window, the user message among them.
  await expect(page.getByText('/review src/main').first()).toBeVisible();
  await expect(page.getByText(ANSWER)).toBeVisible();
  const request = ollama.chats.at(-1)?.messages ?? [];
  expect(request[0]?.content).toContain('Отвечай кратко.');
  expect(request.at(-1)?.content).toContain('Проверь стиль кода по чек-листу.');
  expect(request.at(-1)?.content).toContain('src/main');
});

test('a remembered fact reaches new sessions, a project fact stays out of chats', async ({
  launch,
  ollama,
}) => {
  // Arrange
  const { page } = await launch();
  await send(page, '/remember Пользователя зовут Тестер');
  await expect(page.getByText(/^Запомнено \[\w+\]: Пользователя зовут Тестер$/)).toBeVisible();
  await send(page, '/remember --project Сборка: make e2e');
  await expect(page.getByText(/^Запомнено \[\w+\]: Сборка: make e2e$/)).toBeVisible();

  // Act
  await page.getByRole('button', { name: 'Новый чат' }).click();
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Новый чат');
  await send(page, 'Привет из чата');
  await expect(page.getByText(ANSWER)).toBeVisible();
  const chat = systemPrompt(ollama);
  await page.getByRole('button', { name: 'Новая сессия в project' }).click();
  await expect(page.getByText(ANSWER)).toHaveCount(0);
  await send(page, 'Привет из проекта');
  await expect(page.getByText(ANSWER)).toBeVisible();
  const project = systemPrompt(ollama);

  // Assert
  expect(chat).toContain('Пользователя зовут Тестер');
  expect(chat).not.toContain('make e2e');
  expect(project).toContain('Пользователя зовут Тестер');
  expect(project).toContain('Сборка: make e2e');
});

test('keeps the memory switch of a session after a restart and resume', async ({
  launch,
  ollama,
}) => {
  // Arrange
  const first = await launch();
  await send(first.page, 'Первый вопрос');
  await expect(first.page.getByText(ANSWER)).toBeVisible();
  const memorySwitch = (page: Page) =>
    page
      .getByRole('complementary', { name: 'Панель сессии' })
      .getByRole('switch', { name: 'Память' });
  await memorySwitch(first.page).click();
  await expect(memorySwitch(first.page)).toHaveAttribute('aria-checked', 'false');
  await first.app.close();

  // Act
  const { page } = await launch();
  await page
    .getByRole('group', { name: 'Сессии project' })
    .getByRole('button', { name: 'Первый вопрос', exact: true })
    .click({ timeout: 30_000 });
  await expect(page.getByText(ANSWER)).toBeVisible();
  await send(page, 'Второй вопрос');
  await expect(page.getByText(ANSWER)).toHaveCount(2);

  // Assert
  await expect(memorySwitch(page)).toHaveAttribute('aria-checked', 'false');
  const tools = (ollama.chats.at(-1)?.tools ?? []).map((tool) => tool.function.name);
  expect(tools).not.toContain('memory_save');
  expect(systemPrompt(ollama)).not.toContain('memory_save');
});

test('/init writes INIT.md and its rule reaches the next request', async ({
  launch,
  ollama,
  project,
}) => {
  // Arrange
  const { page } = await launch();
  const panel = page.getByRole('complementary', { name: 'Панель сессии' });

  // Act
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });
  await message.fill('/init');
  await message.press('Enter');
  await page
    .getByRole('region', { name: 'Разрешить «Запись файлов»?' })
    .getByRole('button', { name: 'Разрешить', exact: true })
    .click();
  await expect(page.getByText(INIT_DONE)).toBeVisible();
  await send(page, 'Привет');
  await expect(page.getByText(ANSWER)).toBeVisible();

  // Assert
  expect(await readFile(join(project, 'INIT.md'), 'utf-8')).toContain(INIT_RULE);
  await expect(panel.getByRole('button', { name: /^Открыть файл .*INIT\.md$/ })).toBeVisible();
  expect(systemPrompt(ollama)).toContain(INIT_RULE);
  await expect(
    page
      .getByRole('article')
      .first()
      .getByRole('button', { name: /Запись файлов/ }),
  ).toBeVisible();
});

test('long words do not make the settings and the feed scroll sideways', async ({
  launch,
  harnessHome,
}) => {
  // Arrange
  const long = 'длинное_слово_без_пробелов_'.repeat(6);
  await mkdir(join(harnessHome, 'skills', 'review'), { recursive: true });
  await writeFile(
    join(harnessHome, 'skills', 'review', 'SKILL.md'),
    `---\nname: review\ndescription: ${long}\n---\nТекст\n`,
  );
  const { page } = await launch();
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });

  // Act
  await message.fill(`/remember ${long}`);
  await message.press('Enter');
  await expect(page.getByRole('note').filter({ hasText: long })).toBeVisible();
  await page.getByRole('button', { name: 'Настройки' }).click();
  const settings = page.getByRole('dialog', { name: 'Настройки' });

  // Assert
  for (const tab of ['Память', 'Навыки']) {
    await settings.getByRole('tab', { name: tab }).click();
    await expect(settings.getByText(long)).toBeVisible();
    const wide = await page
      .locator('.thin-scroll')
      .evaluateAll(
        (areas: { scrollWidth: number; clientWidth: number }[]) =>
          areas.filter((area) => area.scrollWidth > area.clientWidth).length,
      );
    expect(wide, tab).toBe(0);
  }
});

test('adds an OpenAI-compatible provider in the settings and talks to it', async ({
  launch,
  openai,
  harnessHome,
}) => {
  // Arrange
  const key = 'sk-e2e-secret-5678';
  const { page } = await launch();
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });

  // Act
  await page.getByRole('button', { name: 'Настройки' }).click();
  const dialog = page.getByRole('dialog', { name: 'Настройки' });
  await dialog.getByRole('tab', { name: 'Провайдеры' }).click();
  await dialog.getByRole('button', { name: 'Добавить' }).click();
  await dialog.getByRole('button', { name: /^DeepSeek/ }).click();
  const form = dialog.getByRole('form', { name: 'Новый провайдер' });
  await form.getByLabel('Идентификатор').fill('work');
  await form.getByLabel('API-ключ').fill(key);
  await form.getByLabel('Адрес API').fill(openai.url);
  await form.getByRole('button', { name: 'Проверить подключение' }).click();
  await expect(form.getByRole('status')).toContainText('Подключение работает');
  await form.getByRole('button', { name: 'Сохранить' }).click();
  const row = dialog.getByRole('listitem', { name: 'DeepSeek' });
  await expect(row).toContainText('••••5678');
  await page.keyboard.press('Escape');
  await expect(dialog).toHaveCount(0);
  await message.fill('/provider work');
  await message.press('Enter');
  await page.getByRole('alertdialog').getByRole('button', { name: 'Переключить' }).click();
  await expect(page.getByRole('button', { name: 'Модель' })).toHaveText(/DeepSeek ·/);
  await send(page, 'Привет');

  // Assert
  await expect(page.getByText(OPENAI_ANSWER)).toBeVisible();
  expect(openai.chats.length).toBeGreaterThanOrEqual(2);
  expect(new Set(openai.authorizations)).toEqual(new Set([`Bearer ${key}`]));
  const stored = await readFile(join(harnessHome, 'providers.json'), 'utf-8');
  expect(stored).toContain('"work"');
  expect(stored).not.toContain(key);
});

test('shows the error screen and the settings when the binary is missing', async ({ launch }) => {
  // Arrange
  const { page } = await launch({ binary: '/nonexistent/harness', start: null });

  // Act
  const alert = page.getByRole('alert').filter({ hasText: 'Harness остановился' });
  await expect(alert).toBeVisible({ timeout: 30_000 });
  await alert.getByRole('button', { name: 'Настройки' }).click();

  // Assert
  await expect(alert.getByRole('button', { name: 'Перезапустить' })).toBeVisible();
  const dialog = page.getByRole('dialog', { name: 'Настройки' });
  await expect(dialog.getByText('Файл не найден')).toBeVisible();
  await expect(dialog.getByText('/nonexistent/harness')).toBeVisible();
});

test('adds a Claude Code provider: finds claude, and its turn calls the harness tools', async ({
  launch,
  claude,
  harnessHome,
}) => {
  // Arrange
  const { page } = await launch();
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });
  await page.getByRole('button', { name: 'Настройки' }).click();
  const dialog = page.getByRole('dialog', { name: 'Настройки' });
  await dialog.getByRole('tab', { name: 'Провайдеры' }).click();
  await dialog.getByRole('button', { name: 'Добавить' }).click();
  await dialog.getByRole('button', { name: /^Claude Code/ }).click();
  const form = dialog.getByRole('form', { name: 'Новый провайдер' });

  // Act
  await expect(form.getByLabel('Вход')).toHaveValue('subscription');
  await expect(form.getByText(/Подписку можно использовать только лично/)).toBeVisible();
  await form.getByLabel('Путь к claude').fill(claude.executable);
  await form.getByRole('button', { name: 'Найти' }).click();
  await expect(form.getByRole('status', { name: 'claude' })).toContainText(CLAUDE_VERSION);
  await form.getByRole('button', { name: 'Проверить подключение' }).click();
  await expect(form.getByText(/^Подключение работает/)).toContainText(CLAUDE_ANSWER);
  await form.getByRole('button', { name: 'Сохранить' }).click();
  await expect(dialog.getByRole('listitem', { name: 'Claude Code' })).toContainText('доступен');
  await page.keyboard.press('Escape');
  await message.fill('/provider claude-code');
  await message.press('Enter');
  await page.getByRole('alertdialog').getByRole('button', { name: 'Переключить' }).click();
  await expect(page.getByRole('button', { name: 'Модель' })).toHaveText(/Claude Code ·/);
  await send(page, `прочитай ${CLAUDE_READ_TRIGGER}`);

  // Assert
  await expect(page.getByText(CLAUDE_READ_DONE)).toBeVisible();
  await expect(page.getByRole('button', { name: /Чтение файлов/ })).toBeVisible();
  const agent = (await claude.starts()).find((args) => args.includes('--mcp-config'));
  expect(agent).toEqual(expect.arrayContaining(['--tools', '', '--strict-mcp-config']));
  const stored = await readFile(join(harnessHome, 'providers.json'), 'utf-8');
  expect(stored).toContain(claude.executable);
});

test('without a project, a workflow starts only after «Новый проект…» adds one', async ({
  launch,
  harnessHome,
  project,
}) => {
  // Arrange
  await mkdir(join(harnessHome, 'workflows'), { recursive: true });
  await writeFile(
    join(harnessHome, 'workflows', 'solo.yml'),
    [
      'name: solo',
      'start: plan',
      'nodes:',
      '  plan:',
      '    type: agent',
      '    provider: ollama',
      `    model: ${FAKE_MODEL}`,
      '    prompt: "{{input}}"',
      '    outcomes:',
      '      done: [end]',
      '',
    ].join('\n'),
  );
  const { app, page } = await launch({ withProject: false });
  await expect(page.getByRole('combobox', { name: 'Сообщение' })).toBeEnabled({
    timeout: 30_000,
  });
  await app.evaluate(({ dialog }, folder) => {
    dialog.showOpenDialog = () => Promise.resolve({ canceled: false, filePaths: [folder] });
  }, project);

  // Act
  await page.getByRole('button', { name: 'Сценарии' }).click();
  await page.getByRole('main', { name: 'Сценарии' }).getByRole('button', { name: /^solo/ }).click();
  await page.getByRole('button', { name: 'Запустить', exact: true }).click();
  const dialog = page.getByRole('dialog', { name: 'Запустить solo' });
  await dialog.getByRole('textbox', { name: 'Задача' }).fill('Задача');

  // Assert
  await expect(dialog.getByRole('alert')).toHaveText(
    'Нет проекта: сценарий работает в папке проекта',
  );
  await expect(dialog.getByRole('button', { name: 'Запустить' })).toBeDisabled();
  await dialog.getByRole('button', { name: 'Новый проект…' }).click();
  await expect(dialog.getByRole('combobox', { name: 'Проект' })).toHaveValue(project);
  await dialog.getByRole('button', { name: 'Запустить' }).click();
  await expect(
    page.getByRole('main', { name: 'Сценарии' }).getByRole('heading', { level: 1 }),
  ).toHaveText('solo');
});

test('explains a node that ran out of visits and names the node that sent it back', async ({
  launch,
  project,
}) => {
  // Arrange
  await mkdir(join(project, '.harness', 'workflows'), { recursive: true });
  await writeFile(
    join(project, '.harness', 'workflows', 'loop.yml'),
    [
      'name: loop',
      'start: spec',
      'nodes:',
      '  spec:',
      '    type: agent',
      '    provider: ollama',
      `    model: ${FAKE_MODEL}`,
      '    maxVisits: 1',
      '    prompt: "Напиши спецификацию: {{input}}"',
      '    outcomes:',
      '      done: [review]',
      '  review:',
      '    type: agent',
      '    provider: ollama',
      `    model: ${FAKE_MODEL}`,
      `    prompt: "${REJECT_TRIGGER} {{spec}}"`,
      '    outcomes:',
      '      valid: [end]',
      '      invalid: [spec]',
      '',
    ].join('\n'),
  );
  const { page } = await launch();
  await expect(page.getByRole('combobox', { name: 'Сообщение' })).toBeEnabled({
    timeout: 30_000,
  });

  // Act
  await page.getByRole('button', { name: 'Сценарии' }).click();
  await page.getByRole('main', { name: 'Сценарии' }).getByRole('button', { name: /^loop/ }).click();
  await page.getByRole('button', { name: 'Запустить', exact: true }).click();
  const dialog = page.getByRole('dialog', { name: 'Запустить loop' });
  await dialog.getByRole('textbox', { name: 'Задача' }).fill('Кнопка');
  await dialog.getByRole('button', { name: 'Запустить' }).click();
  const screen = page.getByRole('main', { name: 'Сценарии' });
  await expect(screen.getByRole('status')).toHaveText('Остановлен на spec', {
    timeout: 30_000,
  });
  // The failed node is selected by itself.

  // Assert
  const node = screen.getByRole('region', { name: 'Узел' });
  const failure = node.getByRole('alert');
  await expect(node.getByRole('tab', { name: 'Ошибка' })).toHaveAttribute('aria-selected', 'true');
  await expect(failure).toContainText('Узел исчерпал лимит посещений');
  await expect(failure).toContainText('Узел выполнялся 1 раз, лимит maxVisits равен 1.');
  await expect(failure).toContainText('Последним его вернул review с исходом invalid');
  await failure.getByRole('button', { name: 'Открыть review' }).click();
  await expect(node.getByRole('heading', { level: 2 })).toHaveText('review');
  await expect(node.getByRole('tab')).toHaveCount(0);

  // A resume gives spec one more visit, and review sends it back again.
  await screen.getByRole('button', { name: 'Продолжить со spec' }).click();
  await expect(node.getByRole('alert', { name: 'spec, посещение 2' })).toBeVisible({
    timeout: 30_000,
  });
  await expect(node.getByRole('article', { name: 'spec, посещение 1' })).toContainText(
    'пройдено продолжением',
  );
  await node.getByRole('tab', { name: 'Ответ' }).click();
  await expect(node.getByRole('alert')).toHaveCount(0);
});

test('runs a workflow file, takes a decision and continues the run after a restart', async ({
  launch,
  ollama,
  project,
}) => {
  // Arrange
  await mkdir(join(project, '.harness', 'workflows'), { recursive: true });
  await writeFile(
    join(project, '.harness', 'workflows', 'feature.yml'),
    [
      'name: feature',
      'start: plan',
      'nodes:',
      '  plan:',
      '    type: agent',
      '    provider: ollama',
      `    model: ${FAKE_MODEL}`,
      '    prompt: "Составь план: {{input}}. Замечания: {{approve}}"',
      '    outcomes:',
      '      done: [approve]',
      '  approve:',
      '    type: decision',
      '    prompt: "Утвердить план? {{plan}}"',
      '    outcomes:',
      '      approved: [code]',
      '      rework: [plan]',
      '  code:',
      '    type: agent',
      '    provider: ollama',
      `    model: ${FAKE_MODEL}`,
      '    prompt: "Реализуй план: {{plan}}"',
      '    outcomes:',
      '      done: [end]',
      '',
    ].join('\n'),
  );
  const first = await launch();
  await expect(first.page.getByRole('combobox', { name: 'Сообщение' })).toBeEnabled({
    timeout: 30_000,
  });
  await first.page.getByRole('button', { name: 'Сценарии' }).click();
  await first.page
    .getByRole('main', { name: 'Сценарии' })
    .getByRole('button', { name: /^feature/ })
    .click();
  await first.page.getByRole('button', { name: 'Запустить', exact: true }).click();
  const dialog = first.page.getByRole('dialog', { name: 'Запустить feature' });
  await expect(dialog.getByText('ollama: plan, code')).toBeVisible();
  await dialog.getByRole('textbox', { name: 'Задача' }).fill('Кнопка выхода');
  await dialog.getByRole('button', { name: 'Запустить' }).click();
  const screen = first.page.getByRole('main', { name: 'Сценарии' });
  await expect(screen.getByRole('status')).toHaveText('Ждёт вашего решения: approve', {
    timeout: 30_000,
  });
  // The sidebar shows the working run on any screen and opens it again.
  const liveRuns = first.page.getByRole('list', { name: 'Идущие запуски feature' });
  await expect(liveRuns).toContainText('Кнопка выхода');
  await expect(liveRuns).toContainText('ждёт решения');
  await first.page.getByRole('button', { name: 'Сценарии' }).click();
  await expect(screen).toHaveCount(0);
  await liveRuns.getByRole('button', { name: /^Кнопка выхода/ }).click();
  // The header shows the stage and the progress, not the task.
  await expect(screen.getByRole('heading', { level: 1 })).toHaveText('feature');
  await expect(screen.getByRole('progressbar', { name: 'Выполнено' })).toHaveText('1 из 3 этапов');
  await expect(screen.getByRole('region', { name: 'Узел' }).getByText(ANSWER)).toBeVisible();
  await screen.getByRole('textbox', { name: 'Комментарий (необязательно)' }).fill('Короче');
  await screen.getByRole('button', { name: 'rework' }).click();
  // The plan runs again with the comment, then the decision waits again.
  await expect
    .poll(() => ollama.chats.at(-1)?.messages?.at(-1)?.content, { timeout: 30_000 })
    .toContain('Замечания: Короче');
  await expect(screen.getByRole('status')).toHaveText('Ждёт вашего решения: approve', {
    timeout: 30_000,
  });

  // Act
  await first.app.close();
  const { page } = await launch();
  await expect(page.getByRole('heading', { name: 'Добро пожаловать в Harness' })).toBeVisible({
    timeout: 30_000,
  });
  await page
    .getByRole('navigation', { name: 'Действия' })
    .getByRole('button', { name: 'Сценарии' })
    .click();
  await page
    .getByRole('main', { name: 'Сценарии' })
    .getByRole('button', { name: /^Кнопка выхода/ })
    .click();
  const run = page.getByRole('main', { name: 'Сценарии' });
  await expect(run.getByRole('status')).toHaveText('Ждёт вашего решения: approve');
  await run.getByRole('button', { name: 'approved' }).click();

  // Assert
  await expect(run.getByRole('status')).toHaveText('Готово', { timeout: 30_000 });
  await expect(run.getByRole('button', { name: 'code: готово' })).toBeVisible();
  await expect(run.getByRole('heading', { name: 'Результат' })).toBeVisible();
  expect(ollama.chats.at(-1)?.messages?.at(-1)?.content).toContain('Реализуй план');
  await run.getByRole('button', { name: 'Назад', exact: true }).click();
  await expect(page.getByRole('list', { name: 'Запуски' }).getByText(/^Готово/)).toBeVisible();
});

test('builds the workflow of the spec in the editor, saves it, opens it again and runs it', async ({
  launch,
  project,
}) => {
  // Arrange
  const { page } = await launch();
  await expect(page.getByRole('combobox', { name: 'Сообщение' })).toBeEnabled({
    timeout: 30_000,
  });
  await page.getByRole('button', { name: 'Сценарии' }).click();
  const screen = page.getByRole('main', { name: 'Сценарии' });
  const properties = screen.getByRole('complementary', { name: 'Свойства' });
  const form = properties.getByRole('form');
  const graph = screen.getByLabel('Граф сценария');
  const agent = { provider: 'ollama', model: FAKE_MODEL };
  const nodes: {
    id: string;
    add: 'Агент' | 'Решение' | 'join';
    prompt?: string;
    tools?: string[];
    outcomes: Record<string, string[]>;
  }[] = [
    {
      id: 'plan',
      add: 'Агент',
      tools: ['Чтение файлов', 'Поиск по содержимому'],
      prompt: 'Составь план. Задача: {{input}} Замечания: {{approve}}',
      outcomes: { done: ['approve'] },
    },
    {
      id: 'approve',
      add: 'Решение',
      prompt: 'Утвердить план? {{plan}}',
      outcomes: { approved: ['code'], rework: ['plan'] },
    },
    {
      id: 'code',
      add: 'Агент',
      tools: ['Чтение файлов', 'Запись файлов'],
      prompt: 'Реализуй план: {{plan}} Ревью: {{review}}',
      outcomes: { done: ['bugs', 'style'] },
    },
    { id: 'bugs', add: 'Агент', prompt: 'Найди ошибки: {{plan}}', outcomes: { done: ['reviews'] } },
    {
      id: 'style',
      add: 'Агент',
      prompt: 'Проверь стиль: {{code}}',
      outcomes: { done: ['reviews'] },
    },
    { id: 'reviews', add: 'join', outcomes: { done: ['review'] } },
    {
      id: 'review',
      add: 'Агент',
      prompt: 'Сведи замечания: {{bugs}} {{style}}',
      outcomes: { approved: ['end'], changes_requested: ['code'] },
    },
  ];

  // Act
  await screen.getByRole('button', { name: 'Создать сценарий' }).click();
  await screen.getByRole('textbox', { name: 'Имя', exact: true }).fill('feature');
  await screen.getByRole('textbox', { name: 'Описание' }).fill('План, код и ревью');
  for (const node of nodes) {
    await screen.getByRole('button', { name: node.add, exact: true }).click();
    const name = form.getByRole('textbox', { name: 'Имя узла', exact: true });
    await name.fill(node.id);
    await name.press('Enter');
    await expect(form).toHaveAccessibleName(`Узел ${node.id}`);
    if (node.add === 'Агент') {
      await form.getByRole('combobox', { name: 'Провайдер' }).selectOption(agent.provider);
      await form.getByRole('combobox', { name: 'Модель' }).selectOption(agent.model);
      for (const tool of node.tools ?? []) {
        await form.getByRole('checkbox', { name: new RegExp(`^${tool}`) }).check();
      }
    }
    if (node.prompt !== undefined) {
      await form.getByRole('textbox', { name: /^(Промпт|Вопрос)/ }).fill(node.prompt);
    }
    // The outcomes: rename the first, add the second from the keyboard.
    const names = Object.keys(node.outcomes);
    if (node.add === 'Агент' && names[0] !== 'done') {
      const first = form.getByRole('textbox', { name: 'Исход' });
      await first.fill(names[0] ?? '');
      await first.press('Enter');
      await form.getByRole('button', { name: 'Исход', exact: true }).click();
      const second = form.getByRole('textbox', { name: 'Исход' }).nth(1);
      await second.fill(names[1] ?? '');
      await second.press('Enter');
    }
  }
  for (const node of nodes) {
    // Nodes are chosen from the keyboard: the canvas may not show them all.
    await graph.getByRole('button', { name: new RegExp(`^${node.id}(:|$)`) }).press('Enter');
    for (const [outcome, targets] of Object.entries(node.outcomes)) {
      for (const target of targets) {
        await form
          .getByRole('combobox', { name: `Добавить цель исхода ${outcome}` })
          .selectOption(target);
      }
    }
  }
  await screen.getByRole('button', { name: 'Сохранить' }).click();
  await expect(screen.getByRole('status')).toHaveText('сохранено');
  await expect(properties.getByText('Проблем нет, можно запускать')).toBeVisible();
  await screen.getByRole('button', { name: 'Назад', exact: true }).click();
  await screen.getByRole('button', { name: /^feature/ }).click();
  const reopened = await readFile(join(project, '.harness', 'workflows', 'feature.yml'), 'utf-8');

  // Assert
  await expect(form).toHaveAccessibleName('Узел plan');
  await expect(form.getByRole('textbox', { name: 'Промпт' })).toHaveValue(nodes[0]?.prompt ?? '');
  await expect(form.getByRole('list', { name: 'Цели исхода done' })).toHaveText('approve');
  await expect(properties.getByText('Проблем нет, можно запускать')).toBeVisible();
  expect(reopened).toContain('start: plan');
  expect(reopened).toContain('type: join');
  expect(reopened).toContain('changes_requested');
  await screen.getByRole('tab', { name: 'YAML' }).click();
  await expect(screen.getByRole('textbox', { name: 'YAML сценария' })).toContainText('start: plan');
  await screen.getByRole('tab', { name: 'Граф' }).click();
  await screen.getByRole('button', { name: 'Запустить', exact: true }).click();
  const dialog = page.getByRole('dialog', { name: 'Запустить feature' });
  await expect(dialog.getByText('ollama: plan, code, bugs, style, review')).toBeVisible();
  await dialog.getByRole('textbox', { name: 'Задача' }).fill('Кнопка выхода');
  await dialog.getByRole('button', { name: 'Запустить' }).click();
  await expect(screen.getByRole('status')).toHaveText('Ждёт вашего решения: approve', {
    timeout: 30_000,
  });
  await expect(screen.getByRole('button', { name: 'plan: готово' })).toBeVisible();
});

test('runs a workflow with an agent in a node, from the editor to the end', async ({
  launch,
  project,
  harnessHome,
}) => {
  // Arrange
  const agents = join(project, '.harness', 'agents');
  await mkdir(agents, { recursive: true });
  for (const name of ['lead', 'reader'] as const) {
    await writeFile(
      join(agents, `${name}.md`),
      `---\nname: ${name}\ndescription: Когда нужен ${name}\nprovider: ollama\nmodel: ${FAKE_MODEL}\n---\n\n${AGENT_ROLES[name].role}\n`,
    );
  }
  await mkdir(harnessHome, { recursive: true });
  const at = '2026-12-24T10:00:00Z';
  await writeFile(
    join(harnessHome, 'memory.jsonl'),
    `${JSON.stringify({ id: '0193cccc-0000-7000-8000-000000000001', scope: 'GLOBAL', agent: 'lead', text: 'Факт ведущего', createdAt: at, updatedAt: at })}\n`,
  );
  const first = await launch();
  const { page } = first;
  await expect(page.getByRole('combobox', { name: 'Сообщение' })).toBeEnabled({
    timeout: 30_000,
  });

  // Act: the limit of agents and the memory of an agent in the settings
  await page.getByRole('button', { name: 'Настройки' }).click();
  const settings = page.getByRole('dialog', { name: 'Настройки' });
  const limit = settings.getByRole('combobox', { name: /^Агентов одновременно/ });
  await expect(limit).toHaveValue('4');
  await limit.selectOption('2');
  await settings.getByRole('tab', { name: 'Память' }).click();
  const own = settings.getByRole('region', { name: 'Память: Агент lead' });
  await expect(own.getByText('Факт ведущего')).toBeVisible();
  await expect(own.getByRole('textbox')).toHaveCount(0);
  await page.keyboard.press('Escape');

  // Act: a node that starts with a model and gets an agent instead
  await page.getByRole('button', { name: 'Сценарии' }).click();
  const screen = page.getByRole('main', { name: 'Сценарии' });
  const properties = screen.getByRole('complementary', { name: 'Свойства' });
  const form = properties.getByRole('form');
  await screen.getByRole('button', { name: 'Создать сценарий' }).click();
  await screen.getByRole('textbox', { name: 'Имя', exact: true }).fill('check');
  await screen.getByRole('button', { name: 'Агент', exact: true }).click();
  await form.getByRole('combobox', { name: 'Провайдер' }).selectOption('ollama');
  await form.getByText('Агент', { exact: true }).nth(1).click();
  await expect(form.getByRole('combobox', { name: 'Провайдер' })).toHaveCount(0);
  await form.getByRole('combobox', { name: 'Агент' }).selectOption('lead');
  await expect(form.getByRole('note', { name: 'Агент lead' })).toContainText('меняет файлы');
  await form.getByRole('textbox', { name: 'Промпт' }).fill('Проверь: {{input}}');
  await form.getByRole('combobox', { name: 'Добавить цель исхода done' }).selectOption('end');
  await expect(properties.getByText('Проблем нет, можно запускать')).toBeVisible();
  await screen.getByRole('button', { name: 'Сохранить' }).click();
  await expect(screen.getByRole('status')).toHaveText('сохранено');
  const file = await readFile(join(project, '.harness', 'workflows', 'check.yml'), 'utf-8');
  await screen.getByRole('button', { name: 'Запустить', exact: true }).click();
  const dialog = page.getByRole('dialog', { name: 'Запустить check' });
  await expect(dialog.getByText('ollama: agent-1 (агент lead)')).toBeVisible();
  await expect(dialog.getByText('agent-1 (агент lead): все инструменты')).toBeVisible();
  await dialog.getByRole('textbox', { name: 'Задача' }).fill('проект');
  await dialog.getByRole('button', { name: 'Запустить' }).click();

  // Assert: the feed of the node has the card of the agent its agent called
  // The first status is that of the run: a working agent has one of its own.
  await expect(screen.getByRole('status').first()).toHaveText('Готово', { timeout: 30_000 });
  const panel = screen.getByRole('region', { name: 'Узел', exact: true });
  await expect(panel.getByText('агент lead')).toBeVisible();
  await panel.getByRole('button', { name: /^Агент reader/ }).click();
  await expect(panel.getByText(AGENT_ROLES.reader.answer)).toBeVisible();
  expect(file).toContain('agent: lead');
  expect(file).not.toContain('provider');

  // Assert: a stored run shows the same, and the limit is kept
  await first.app.close();
  const again = (await launch()).page;
  await again
    .getByRole('navigation', { name: 'Действия' })
    .getByRole('button', { name: 'Сценарии' })
    .click({ timeout: 30_000 });
  await again
    .getByRole('list', { name: 'Запуски' })
    .getByRole('button', { name: /^проект/ })
    .click();
  await again.getByRole('button', { name: 'agent-1: готово' }).click();
  await again.getByRole('button', { name: /^Агент reader/ }).click();
  await expect(again.getByText(AGENT_ROLES.reader.answer)).toBeVisible();
  await again.getByRole('button', { name: 'Настройки' }).click();
  await expect(again.getByRole('combobox', { name: /^Агентов одновременно/ })).toHaveValue('2');
});

test('leads an agent from the form to a file, the CLI, an import and a deletion', async ({
  launch,
  project,
  harnessHome,
}) => {
  // Arrange
  const { app, page } = await launch();
  await expect(page.getByRole('combobox', { name: 'Сообщение' })).toBeEnabled({
    timeout: 30_000,
  });
  const screen = page.getByRole('main', { name: 'Агенты' });
  const form = screen.getByRole('form', { name: 'Агент' });
  const list = screen.getByRole('list', { name: 'В проекте' });
  const file = join(project, '.harness', 'agents', 'reviewer.md');
  const exported = join(project, 'exported.md');
  const workflows = join(project, '.harness', 'workflows');
  await mkdir(workflows, { recursive: true });
  await writeFile(
    join(workflows, 'check.yml'),
    'name: check\nstart: look\nnodes:\n  look:\n    type: agent\n    agent: reviewer\n' +
      '    prompt: Проверь\n    outcomes:\n      done: [end]\n',
  );
  await app.evaluate(({ dialog }, path) => {
    dialog.showSaveDialog = () => Promise.resolve({ canceled: false, filePath: path });
    dialog.showOpenDialog = () => Promise.resolve({ canceled: false, filePaths: [path] });
  }, exported);

  // Act: create, with a problem to fix
  await page.keyboard.press('ControlOrMeta+k');
  await page.getByRole('combobox', { name: 'Поиск сессий и команд' }).fill('агенты');
  await page.keyboard.press('Enter');
  await screen.getByRole('button', { name: 'Создать агента' }).click();
  await form.getByRole('textbox', { name: 'Имя' }).fill('reviewer');
  await form.getByRole('textbox', { name: 'Описание' }).fill('Проверяет код');
  await form.getByRole('textbox', { name: 'Роль' }).fill('Ты ревьюер.');
  const provider = form.getByRole('combobox', { name: 'Провайдер' });
  await expect(provider).toHaveAttribute('aria-invalid', 'true');
  await provider.selectOption('ollama');
  await form.getByRole('combobox', { name: 'Модель' }).selectOption(FAKE_MODEL);
  await form.getByRole('combobox', { name: 'Режим разрешений' }).selectOption('plan');
  await expect(provider).toHaveAttribute('aria-invalid', 'false');
  await form.getByRole('textbox', { name: 'Роль' }).press('ControlOrMeta+s');
  await expect(screen.getByRole('status')).toHaveText('сохранено');
  const saved = await readFile(file, 'utf-8');
  const cli = await promisify(execFile)(HARNESS_BIN, ['agents', 'validate', 'reviewer'], {
    cwd: project,
    env: { ...process.env, HARNESS_HOME: harnessHome },
  });

  // Act: export for Claude Code, then import the file over the agent
  await screen.getByRole('button', { name: 'Выгрузить .md' }).click();
  await expect.poll(() => existsSync(exported)).toBe(true);
  await screen.getByRole('button', { name: 'Назад' }).click();
  await screen.getByRole('button', { name: 'Импортировать' }).click();
  await expect(form.getByRole('combobox', { name: 'Модель' })).toHaveValue(FAKE_MODEL);
  await form.getByRole('textbox', { name: 'Описание' }).fill('Проверяет тесты');
  await screen.getByRole('button', { name: 'Сохранить' }).click();
  await page
    .getByRole('alertdialog', { name: 'Агент уже есть' })
    .getByRole('button', { name: 'Заменить' })
    .click();
  await expect(screen.getByRole('status')).toHaveText('сохранено');
  const replaced = await readFile(file, 'utf-8');

  // Act: delete
  await screen.getByRole('button', { name: 'Назад' }).click();
  await list.getByRole('button', { name: 'Действия с reviewer' }).click();
  await page.getByRole('menuitem', { name: 'Удалить…' }).click();
  const confirm = page.getByRole('alertdialog', { name: 'Удалить агента?' });
  await expect(confirm).toContainText('check');
  await confirm.getByRole('button', { name: 'Удалить' }).click();

  // Assert
  await expect(screen.getByText('Агентов пока нет')).toBeVisible();
  expect(existsSync(file)).toBe(false);
  expect(saved).toContain('permissionMode: plan');
  expect(cli.stdout).toContain('reviewer');
  expect(await readFile(exported, 'utf-8')).toContain(`harness-model: ollama/${FAKE_MODEL}`);
  expect(replaced).toContain('Проверяет тесты');
  await page.getByRole('button', { name: 'Сценарии' }).click();
  await expect(page.getByRole('main', { name: 'Сценарии' })).toBeVisible();
  await expect(screen).toHaveCount(0);
});

test('shows agents of a chat: consent, parallel and nested work, export, the stored feed', async ({
  launch,
  project,
}) => {
  // Arrange
  const agents = join(project, '.harness', 'agents');
  await mkdir(agents, { recursive: true });
  for (const [name, { role }] of Object.entries(AGENT_ROLES)) {
    await writeFile(
      join(agents, `${name}.md`),
      `---\nname: ${name}\ndescription: Когда нужен ${name}\nprovider: ollama\nmodel: ${FAKE_MODEL}\n---\n\n${role}\n`,
    );
  }
  const first = await launch();
  const { app, page } = first;
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });
  const allow = async (name: string, text: string) => {
    const question = page.getByRole('region', { name });
    await expect(question).toContainText(text);
    await expect(question.getByRole('button', { name: /Разрешать всегда/ })).toHaveCount(0);
    await question.getByRole('button', { name: 'Разрешить', exact: true }).click();
    await expect(question).toBeHidden();
  };
  const write = page.getByRole('region', { name: 'Разрешить «Запись файлов»?' });
  const exported = join(project, 'agents.md');
  await app.evaluate(({ dialog }, path) => {
    dialog.showSaveDialog = () => Promise.resolve({ canceled: false, filePath: path });
  }, exported);

  // Act: the model chose the agents, so each of them needs consent
  await message.fill(`${AGENTS_TRIGGER} проверку`);
  await message.press('Enter');
  await allow('Запустить агента «lead»?', 'проверь проект');
  await allow('Запустить агента «writer»?', 'запиши итог');
  await expect(write).toContainText('спрашивает агент writer');
  await write.getByRole('button', { name: 'Разрешить', exact: true }).click();
  await expect(page.getByText(AGENTS_DONE)).toBeVisible();

  // Assert: the work of each agent is in its card
  const lead = page.getByRole('button', { name: /^Агент lead/ });
  const nested = page
    .getByRole('region', { name: 'Работа агента lead' })
    .getByRole('button', { name: /^Агент reader/ });
  await expect(page.getByRole('button', { name: /^Агент writer/ })).toBeVisible();
  await expect(page.getByText(AGENT_ROLES.lead.answer)).toHaveCount(0);
  await lead.click();
  await expect(page.getByText(AGENT_ROLES.lead.answer)).toBeVisible();
  await nested.click();
  await expect(page.getByText(AGENT_ROLES.reader.answer)).toBeVisible();

  // Act: export with the work of the agents
  await page.getByRole('button', { name: 'Экспорт сессии' }).click();
  const dialog = page.getByRole('dialog', { name: 'Экспорт сессии' });
  await dialog.getByRole('checkbox', { name: 'Работа агентов' }).check();
  await dialog.getByRole('button', { name: 'Экспортировать…' }).click();
  await expect(dialog).toBeHidden();
  expect(await readFile(exported, 'utf-8')).toContain(AGENT_ROLES.reader.answer);

  // Act: with the autostart on only the write is asked about
  await page
    .getByRole('complementary', { name: 'Панель сессии' })
    .getByRole('switch', { name: 'Автозапуск агентов' })
    .click();
  await message.fill(`${AGENTS_TRIGGER} ещё раз`);
  await message.press('Enter');
  await expect(write).toBeVisible();
  await write.getByRole('button', { name: 'Разрешить', exact: true }).click();
  await expect(page.getByText(AGENTS_DONE)).toHaveCount(2);

  // Act: the chat is opened again
  await app.close();
  const again = (await launch()).page;
  await again
    .getByRole('group', { name: 'Сессии project' })
    .getByRole('button', { name: `${AGENTS_TRIGGER} проверку`, exact: true })
    .click({ timeout: 30_000 });
  await again
    .getByRole('button', { name: /^Агент lead/ })
    .first()
    .click();
  await expect(again.getByText(AGENT_ROLES.lead.answer)).toBeVisible();
  await again
    .getByRole('region', { name: 'Работа агента lead' })
    .getByRole('button', { name: /^Агент reader/ })
    .click();
  await expect(again.getByText(AGENT_ROLES.reader.answer)).toBeVisible();
  await expect(again.getByRole('switch', { name: 'Автозапуск агентов' })).toBeChecked();
});

test('shows the file of an agent the model creates before it is written', async ({
  launch,
  project,
}) => {
  // Arrange
  const { page } = await launch();
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });
  const file = join(project, '.harness', 'agents', 'newcomer.md');
  const question = page.getByRole('region', { name: 'Разрешить «Создание агента»?' });

  // Act
  await message.fill(NEW_AGENT_TRIGGER);
  await message.press('Enter');
  await expect(question).toContainText(file);
  await expect(question).toContainText('Область: этот проект');
  await expect(question).toContainText(NEW_AGENT_ROLE);
  await expect(question.getByRole('button', { name: /Разрешать всегда/ })).toHaveCount(0);
  const before = existsSync(file);
  await question.getByRole('button', { name: 'Разрешить', exact: true }).click();
  await expect(question).toBeHidden();

  // Assert
  await expect(page.getByText(NOTE_DONE)).toBeVisible();
  expect(before).toBe(false);
  expect(await readFile(file, 'utf-8')).toContain(NEW_AGENT_ROLE);
  const sidebar = page.getByRole('list', { name: 'Агенты' });
  await sidebar.getByRole('button', { name: 'newcomer', exact: true }).click();
  await expect(
    page.getByRole('form', { name: 'Агент' }).getByRole('textbox', { name: 'Имя' }),
  ).toHaveValue('newcomer');
});

test('starts a new chat with the default provider and model of the settings', async ({
  launch,
  ollama,
}) => {
  // Arrange
  const { page } = await launch({ start: null });
  await page.getByRole('button', { name: 'Настройки' }).click({ timeout: 30_000 });
  const dialog = page.getByRole('dialog', { name: 'Настройки' });
  await dialog.getByLabel('Провайдер по умолчанию').selectOption('ollama');
  const model = dialog.getByLabel('Модель по умолчанию');
  await expect(model.getByRole('option', { name: FAKE_MODEL })).toBeAttached();
  await model.selectOption(FAKE_MODEL);
  await page.keyboard.press('Escape');

  // Act
  await page
    .getByRole('navigation', { name: 'Действия' })
    .getByRole('button', { name: /^Новый чат/ })
    .click();
  await send(page, 'Вопрос');

  // Assert
  await expect(page.getByText(ANSWER)).toBeVisible();
  expect(ollama.chats.at(-1)?.model).toBe(FAKE_MODEL);
});

test('a narrow window opens the panel over the chat, full screen moves the logo up', async ({
  launch,
}) => {
  // Arrange
  const { app, page } = await launch();
  await expect(page.getByRole('combobox', { name: 'Сообщение' })).toBeEnabled({ timeout: 30_000 });
  const panel = page.getByRole('complementary', { name: 'Панель сессии' });
  const resize = (width: number) =>
    app.evaluate(({ BrowserWindow }, w) => {
      BrowserWindow.getAllWindows()[0]?.setSize(w, 700);
    }, width);

  // Act and assert: hidden by default, opens over the chat, Esc closes it
  await resize(980);
  await expect(panel).toHaveCount(0);
  const chat = await page.getByRole('main').boundingBox();
  await page.getByRole('button', { name: 'Показать панель' }).click();
  await expect(panel).toBeVisible();
  expect((await page.getByRole('main').boundingBox())?.width).toBe(chat?.width);
  await page.keyboard.press('Escape');
  await expect(panel).toHaveCount(0);

  // Act and assert: the button of the sidebar keeps its place, the logo joins its row
  await resize(1300);
  await expect(panel).toBeVisible();
  const toggle = page.getByRole('button', { name: 'Скрыть боковую панель' });
  const logo = page.getByText('Harness', { exact: true });
  const before = { toggle: await toggle.boundingBox(), logo: await logo.boundingBox() };
  await app.evaluate(({ BrowserWindow }) => {
    BrowserWindow.getAllWindows()[0]?.setFullScreen(true);
  });
  if (process.platform === 'darwin') {
    await expect.poll(async () => (await logo.boundingBox())?.y).toBeLessThan(before.logo?.y ?? 0);
  }
  expect(await toggle.boundingBox()).toEqual(before.toggle);
  await app.evaluate(({ BrowserWindow }) => {
    BrowserWindow.getAllWindows()[0]?.setFullScreen(false);
  });
  await expect.poll(async () => (await logo.boundingBox())?.y).toBe(before.logo?.y);
});
