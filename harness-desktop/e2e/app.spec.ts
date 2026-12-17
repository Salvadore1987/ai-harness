import { readFile } from 'node:fs/promises';
import { join } from 'node:path';
import { ANSWER, NOTE_DONE, NOTE_PATH, THOUGHT } from './fake-ollama';
import { expect, harnessBuilt, HARNESS_BIN, test } from './app';

test.skip(
  !harnessBuilt,
  `Native harness not built at ${HARNESS_BIN}: ./gradlew :harness-bootstrap:nativeCompile`,
);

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

test('runs an agent turn and shows the written file in the right panel', async ({
  launch,
  project,
}) => {
  // Arrange
  const { page } = await launch();
  const message = page.getByRole('combobox', { name: 'Сообщение' });
  await expect(message).toBeEnabled({ timeout: 30_000 });
  await message.fill('/mode agent');
  await message.press('Enter');
  await expect(page.getByText(/Режим agent: модель читает и меняет файлы/)).toBeVisible();

  // Act
  await message.fill('создай заметку');
  await message.press('Enter');

  // Assert
  await expect(page.getByText(NOTE_DONE)).toBeVisible();
  await expect(page.getByRole('button', { name: /write_file/ })).toBeVisible();
  expect(await readFile(join(project, NOTE_PATH), 'utf-8')).toContain('Создано агентом');

  const panel = page.getByRole('complementary', { name: 'Панель сессии' });
  await panel.getByRole('button', { name: /notes\.md/ }).click();
  await expect(panel.getByRole('heading', { name: 'Заметки' })).toBeVisible();
  await expect(panel.getByRole('button', { name: 'Открыть в Finder' })).toBeEnabled();
});

test('shows the error screen and the settings when the binary is missing', async ({ launch }) => {
  // Arrange
  const { page } = await launch({ binary: '/nonexistent/harness' });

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
