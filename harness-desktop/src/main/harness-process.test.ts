import { resolve } from 'node:path';
import { afterEach, describe, expect, it } from 'vitest';
import type { HarnessStatus, Notification } from '../shared/protocol';
import { HarnessProcess } from './harness-process';

const FAKE_HARNESS = resolve(__dirname, '../../test/fixtures/fake-harness.mjs');

const started: HarnessProcess[] = [];

function createHarness(mode: string, command = process.execPath) {
  const statuses: HarnessStatus[] = [];
  const notifications: Notification[] = [];
  const harness = new HarnessProcess(
    {
      command,
      args: [FAKE_HARNESS],
      env: { ...process.env, FAKE_MODE: mode },
      clientName: 'harness-desktop test',
      maxRestarts: 2,
      restartDelayMs: 10,
      shutdownTimeoutMs: 300,
    },
    {
      onNotification: (notification) => notifications.push(notification),
      onStatus: (status) => statuses.push(status),
    },
  );
  started.push(harness);
  return { harness, statuses, notifications };
}

async function waitFor(condition: () => boolean, timeoutMs = 5_000): Promise<void> {
  const deadline = Date.now() + timeoutMs;
  while (!condition()) {
    if (Date.now() > deadline) {
      throw new Error('condition not met in time');
    }
    await new Promise((r) => setTimeout(r, 10));
  }
}

afterEach(async () => {
  await Promise.all(started.splice(0).map((harness) => harness.stop()));
});

describe('HarnessProcess', () => {
  it('spawns serve --stdio, initializes and becomes ready', async () => {
    // Arrange
    const { harness, statuses, notifications } = createHarness('normal');

    // Act
    await harness.start();

    // Assert
    expect(statuses.map((s) => s.state)).toEqual(['starting', 'ready']);
    const ready = harness.status;
    expect(ready.state).toBe('ready');
    if (ready.state === 'ready') {
      expect(ready.info.harnessVersion).toBe('fake');
      expect((ready.info as unknown as { args: string[] }).args).toEqual(['serve', '--stdio']);
    }
    await waitFor(() => notifications.length > 0);
    expect(notifications[0]).toEqual({
      method: 'log',
      params: { level: 'info', message: 'hello' },
    });
  });

  it('matches responses to requests and surfaces RPC errors', async () => {
    // Arrange
    const { harness } = createHarness('normal');
    await harness.start();

    // Act
    const listed = await harness.request('session.list', { cwd: '/tmp' });
    const failed = await harness.request('context.usage', undefined).catch((e: unknown) => e);

    // Assert
    expect(listed).toEqual({ sessions: [], echo: { cwd: '/tmp' } });
    expect(failed).toMatchObject({ code: -32601, harnessCode: '000000' });
  });

  it('refuses requests before the process is ready', async () => {
    // Arrange
    const { harness } = createHarness('normal');

    // Act
    const result = await harness.request('provider.list', undefined).catch((e: unknown) => e);

    // Assert
    expect(result).toMatchObject({ message: 'Harness не запущен' });
  });

  it('shuts down gracefully with shutdown', async () => {
    // Arrange
    const { harness, statuses } = createHarness('normal');
    await harness.start();

    // Act
    await harness.stop();

    // Assert
    expect(statuses.at(-1)).toEqual({ state: 'stopped' });
  });

  it('kills a process that ignores shutdown', async () => {
    // Arrange
    const { harness, statuses } = createHarness('hang');
    await harness.start();

    // Act
    await harness.stop();

    // Assert
    expect(statuses.at(-1)).toEqual({ state: 'stopped' });
  });

  it('restarts after a crash and fails with stderr once the limit is reached', async () => {
    // Arrange
    const { harness, statuses } = createHarness('crash');

    // Act
    await harness.start();
    await waitFor(() => harness.status.state === 'failed');

    // Assert
    expect(statuses.map((s) => s.state)).toEqual([
      'starting',
      'restarting',
      'restarting',
      'failed',
    ]);
    const failed = harness.status;
    if (failed.state === 'failed') {
      expect(failed.reason).toBe('Harness завершился (код 3)');
      expect(failed.stderr).toContain('boom: native image crashed');
    }
  });

  it('restarts a ready process that dies and rejects its pending requests', async () => {
    // Arrange
    const { harness, statuses } = createHarness('normal');
    await harness.start();

    // Act
    const pending = harness
      .request('crash.now' as 'provider.list', undefined)
      .catch((e: unknown) => e);
    await waitFor(() => statuses.filter((s) => s.state === 'ready').length === 2);

    // Assert
    expect(await pending).toMatchObject({ message: 'Harness завершился (код 7)' });
    expect(statuses.map((s) => s.state)).toEqual(['starting', 'ready', 'restarting', 'ready']);
  });

  it('fails without restart when initialize is rejected', async () => {
    // Arrange
    const { harness, statuses } = createHarness('bad-protocol');

    // Act
    await harness.start();

    // Assert
    expect(statuses.map((s) => s.state)).toEqual(['starting', 'failed']);
    expect(harness.status).toMatchObject({ reason: 'Несовместимая версия протокола' });
  });

  it('fails without restart when the harness speaks another protocol', async () => {
    // Arrange
    const { harness, statuses } = createHarness('old-protocol');

    // Act
    await harness.start();

    // Assert
    expect(statuses.map((s) => s.state)).toEqual(['starting', 'failed']);
    expect(harness.status).toMatchObject({
      reason:
        'Harness работает с протоколом 1, приложению нужен 4.2. Обновите harness или приложение',
    });
  });

  it('fails when the binary does not exist', async () => {
    // Arrange
    const { harness } = createHarness('normal', '/nonexistent/harness');

    // Act
    await harness.start();

    // Assert
    expect(harness.status.state).toBe('failed');
    expect(harness.status).toMatchObject({
      reason: expect.stringContaining('Не удалось запустить /nonexistent/harness') as unknown,
    });
  });

  it('restart() stops the running process and starts a new one', async () => {
    // Arrange
    const { harness, statuses } = createHarness('normal');
    await harness.start();

    // Act
    await harness.restart();
    const listed = await harness.request('session.list', {});

    // Assert
    expect(statuses.map((s) => s.state)).toEqual([
      'starting',
      'ready',
      'stopped',
      'starting',
      'ready',
    ]);
    expect(listed).toMatchObject({ sessions: [] });
  });

  it('restart() after setCommand() runs the new binary', async () => {
    // Arrange
    const { harness } = createHarness('normal', '/nonexistent/harness');
    await harness.start();

    // Act
    harness.setCommand(process.execPath);
    await harness.restart();

    // Assert
    expect(harness.command).toBe(process.execPath);
    expect(harness.status.state).toBe('ready');
  });
});
