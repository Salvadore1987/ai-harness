import { beforeEach, describe, expect, it } from 'vitest';
import { createStore } from 'zustand/vanilla';
import type { HarnessApi, HarnessFailure } from '@shared/api';
import { defaultPrefs } from '@shared/prefs';
import type { Compaction, ContextUsage, SessionState, SessionSummary } from '@shared/protocol';
import type { InfoEntry } from '../lib/chat';
import type { ChatStore } from './chat';
import type { ExportStore } from './export';
import { createCommandRunner, type CommandRunner } from './commands';
import type { WorkspaceStore } from './workspace';

const SESSION: SessionState = {
  sessionId: '0193aaaa-0001',
  title: null,
  cwd: '/work/app',
  provider: 'ollama',
  model: 'qwen3.5:27b',
  mode: 'chat',
  thinkingEnabled: false,
  thinkingSupported: true,
  toolsSupported: true,
};

function summary(sessionId: string, title: string): SessionSummary {
  return {
    sessionId,
    title,
    provider: 'ollama',
    model: 'qwen3.5:27b',
    createdAt: '2026-12-17T10:00:00Z',
    messageCount: 2,
  };
}

const HF_MODEL = 'hf.co/HauhauCS/Qwen3.8-27B-Uncensored-HauhauCS-Aggressive-MTP-GGUF:IQ2_M';

function failure(code: number, message: string): HarnessFailure {
  return { code, message, harnessCode: String(code) };
}

/** Records what the commands ask of the workspace, the chat and the harness. */
class Fixture {
  readonly actions: string[] = [];
  readonly infos: Omit<InfoEntry, 'kind' | 'key'>[] = [];
  readonly compactions: Compaction[] = [];
  compaction: Compaction = { compacted: false, summarized: false, tokensBefore: 0, tokensAfter: 0 };
  usage: ContextUsage = { usedTokens: 8000, budgetTokens: 32000, percent: 25 };

  readonly workspace = createStore(() => ({
    session: SESSION,
    prefs: { ...defaultPrefs(), activeProject: '/work/app' },
    chatsDirectory: '/home/.harness/chats',
    sessionsByCwd: {
      '/work/app': [
        summary('0193aaaa-0001', 'Текущая'),
        summary('0193bbbb-0002', 'Вчерашняя'),
        summary('0193bbbc-0003', 'Позавчерашняя'),
      ],
    },
    providers: [],
    contextUsage: null as ContextUsage | null,
    refreshSessions: () => Promise.resolve(),
    refreshProviders: () => Promise.resolve(),
    refreshContext: () => {
      this.actions.push('refreshContext');
      return Promise.resolve();
    },
    resumeSession: (sessionId: string, cwd: string) => {
      this.actions.push(`resume ${sessionId} ${cwd}`);
      return Promise.resolve();
    },
    setThinking: (enabled: boolean) => {
      this.actions.push(`thinking ${String(enabled)}`);
      return Promise.resolve();
    },
    setMode: (mode: string) => {
      this.actions.push(`mode ${mode}`);
      return Promise.resolve();
    },
    switchModel: (model: string) => {
      this.actions.push(`model ${model}`);
      return Promise.resolve();
    },
    requestProviderSwitch: (provider: string) => {
      this.actions.push(`provider ${provider}`);
    },
    newSession: () => {
      this.actions.push('new');
      return Promise.resolve();
    },
  }));

  readonly chat = createStore(() => ({
    addInfo: (title: string, lines: readonly string[] = [], tone: InfoEntry['tone'] = 'info') => {
      this.infos.push({ title, lines: [...lines], tone });
    },
    addCompaction: (compaction: Compaction) => {
      this.compactions.push(compaction);
    },
    saveAnswer: (path?: string) => {
      this.actions.push(`save ${path ?? ''}`);
      return Promise.resolve();
    },
  }));

  readonly exporter = createStore(() => ({
    openCurrent: () => {
      this.actions.push('export');
      return this.exportable;
    },
  }));

  exportable = true;

  readonly api = {
    session: { compact: () => Promise.resolve(this.compaction) },
    context: { usage: () => Promise.resolve(this.usage) },
    tools: {
      list: () =>
        Promise.resolve({
          tools: [
            {
              name: 'read_file',
              description: 'Read a UTF-8 text file. Every line is prefixed with its number.',
              source: 'builtin',
              server: null,
            },
          ],
        }),
    },
    model: {
      list: () =>
        Promise.resolve({
          models: ['qwen3.5:27b', 'qwen3-embedding:8b', HF_MODEL].map((name) => ({
            name,
            parameterSize: '27B',
            quantization: 'Q4_K_M',
            thinkingSupported: true,
            toolsSupported: true,
            pid: null,
          })),
        }),
      stop: ({ target }: { target: string }) =>
        target === 'nope'
          ? // eslint-disable-next-line @typescript-eslint/prefer-promise-reject-errors -- preload rejects with plain HarnessFailure objects
            Promise.reject(failure(300005, 'Модель nope не загружена'))
          : Promise.resolve({ name: target, pid: 42 }),
    },
  };

  runner(): CommandRunner {
    return createCommandRunner(
      this.api as unknown as HarnessApi,
      this.workspace as unknown as WorkspaceStore,
      this.chat as unknown as ChatStore,
      this.exporter as unknown as ExportStore,
    );
  }
}

describe('slash command runner', () => {
  let fixture: Fixture;
  let runner: CommandRunner;

  beforeEach(() => {
    fixture = new Fixture();
    runner = fixture.runner();
  });

  it('reports an unknown command', async () => {
    // Arrange
    const input = { name: '/frobnicate', argument: '' };

    // Act
    await runner.run(input);

    // Assert
    expect(fixture.infos).toEqual([
      { title: 'Неизвестная команда /frobnicate', lines: ['Список команд — /help'], tone: 'error' },
    ]);
  });

  it('/resume without id continues the latest other session', async () => {
    // Arrange
    const input = { name: '/resume', argument: '' };

    // Act
    await runner.run(input);

    // Assert
    expect(fixture.actions).toEqual(['resume 0193bbbb-0002 /work/app']);
  });

  it('/resume resolves a unique id prefix and refuses an ambiguous one', async () => {
    // Arrange
    const unique = { name: '/resume', argument: '0193bbbc' };
    const ambiguous = { name: '/resume', argument: '0193bb' };

    // Act
    await runner.run(unique);
    await runner.run(ambiguous);

    // Assert
    expect(fixture.actions).toEqual(['resume 0193bbbc-0003 /work/app']);
    expect(fixture.infos[0]?.tone).toBe('error');
    expect(fixture.infos[0]?.lines).toHaveLength(2);
  });

  it('/think and /mode change the session, bad arguments are reported', async () => {
    // Arrange
    const inputs = [
      { name: '/think', argument: 'on' },
      { name: '/mode', argument: 'Agent' },
      { name: '/think', argument: 'maybe' },
    ];

    // Act
    for (const input of inputs) {
      await runner.run(input);
    }

    // Assert
    expect(fixture.actions).toEqual(['thinking true', 'mode agent']);
    expect(fixture.infos).toEqual([
      { title: 'Ожидается /think on или /think off', lines: [], tone: 'error' },
    ]);
  });

  it('/mode agent in a chat is an error and leaves the mode alone', async () => {
    // Arrange
    fixture.workspace.setState({ session: { ...SESSION, cwd: '/home/.harness/chats' } });
    const inputs = [
      { name: '/mode', argument: 'agent' },
      { name: '/mode', argument: 'chat' },
    ];

    // Act
    for (const input of inputs) {
      await runner.run(input);
    }

    // Assert
    expect(fixture.actions).toEqual(['mode chat']);
    expect(fixture.infos).toEqual([
      {
        title: 'В чате режим agent недоступен',
        lines: ['Инструменты и файлы работают в сессиях проектов: начните сессию в проекте'],
        tone: 'error',
      },
    ]);
  });

  it('/clear starts a new session of the same context', async () => {
    // Arrange
    const input = { name: '/clear', argument: '' };

    // Act
    await runner.run(input);

    // Assert
    expect(fixture.actions).toEqual(['new']);
  });

  it('/provider asks to switch to a known provider only', async () => {
    // Arrange
    const known = { name: '/provider', argument: 'anthropic' };
    const unknown = { name: '/provider', argument: 'openai' };

    // Act
    await runner.run(known);
    await runner.run(unknown);

    // Assert
    expect(fixture.actions).toEqual(['provider anthropic']);
    expect(fixture.infos[0]?.title).toBe('Неизвестный провайдер «openai»');
  });

  it('/context prints the usage and updates the ring', async () => {
    // Arrange
    const input = { name: '/context', argument: '' };

    // Act
    await runner.run(input);

    // Assert
    expect(fixture.workspace.getState().contextUsage).toEqual(fixture.usage);
    expect(fixture.infos[0]?.title).toMatch(/^Контекст: 8\s000 из 32\s000 токенов \(25%\)$/u);
  });

  it('/compact adds the compaction note or says there is nothing to compact', async () => {
    // Arrange
    const done = { compacted: true, summarized: true, tokensBefore: 9000, tokensAfter: 2000 };

    // Act
    await runner.run({ name: '/compact', argument: '' });
    fixture.compaction = done;
    await runner.run({ name: '/compact', argument: '' });

    // Assert
    expect(fixture.infos.map((info) => info.title)).toEqual([
      'Сжимать нечего: история уже короткая',
    ]);
    expect(fixture.compactions).toEqual([done]);
    expect(fixture.actions).toEqual(['refreshContext', 'refreshContext']);
  });

  it('/save passes the path to the chat', async () => {
    // Arrange
    const input = { name: '/save', argument: 'notes/answer.md' };

    // Act
    await runner.run(input);

    // Assert
    expect(fixture.actions).toEqual(['save notes/answer.md']);
  });

  it('/export opens the export dialog of the open session', async () => {
    // Arrange
    const input = { name: '/export', argument: '' };

    // Act
    await runner.run(input);

    // Assert
    expect(fixture.actions).toEqual(['export']);
    expect(fixture.infos).toEqual([]);
  });

  it('/export without a stored turn explains that there is nothing to export', async () => {
    // Arrange
    fixture.exportable = false;

    // Act
    await runner.run({ name: '/export', argument: '' });

    // Assert
    expect(fixture.infos.map((info) => info.title)).toEqual([
      'Экспортировать нечего: в сессии ещё нет сообщений',
    ]);
  });

  it('shows a harness error as the command output', async () => {
    // Arrange
    const input = { name: '/stop', argument: 'nope' };

    // Act
    await runner.run(input);

    // Assert
    expect(fixture.infos).toEqual([
      { title: '/stop: Модель nope не загружена', lines: [], tone: 'error' },
    ]);
  });

  it('/tools prints one line per tool with the first sentence of its description', async () => {
    // Arrange
    const input = { name: '/tools', argument: '' };

    // Act
    await runner.run(input);

    // Assert
    expect(fixture.infos).toEqual([
      {
        title: 'Инструменты (1)',
        lines: [`${'read_file'.padEnd(28)} Read a UTF-8 text file.`],
        tone: 'info',
      },
    ]);
  });

  it('/model accepts the short name shown by /list and refuses an ambiguous one', async () => {
    // Arrange
    const short = { name: '/model', argument: 'Qwen3.8-27B' };
    const ambiguous = { name: '/model', argument: 'qwen3' };

    // Act
    await runner.run(short);
    await runner.run(ambiguous);

    // Assert
    expect(fixture.actions).toEqual([`model ${HF_MODEL}`]);
    expect(fixture.infos.map((info) => info.tone)).toEqual(['error']);
  });

  it('/list prints shortened model names in one column', async () => {
    // Arrange
    const input = { name: '/list', argument: '' };

    // Act
    await runner.run(input);

    // Assert
    const lines = fixture.infos[0]?.lines ?? [];
    expect(lines[0]).toMatch(/^● qwen3\.5:27b {21} 27B/u);
    expect(lines[2]).toMatch(/^○ Qwen3\.8-27B-.*….*GGUF:IQ2_M 27B/u);
  });
});
