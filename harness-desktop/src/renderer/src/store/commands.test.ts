import { beforeEach, describe, expect, it } from 'vitest';
import { createStore } from 'zustand/vanilla';
import type { HarnessApi, HarnessFailure } from '@shared/api';
import { defaultPrefs } from '@shared/prefs';
import type {
  Compaction,
  ContextUsage,
  MemoryEntry,
  SessionState,
  SessionSummary,
  SkillSummary,
} from '@shared/protocol';
import type { InfoEntry } from '../lib/chat';
import type { ChatStore } from './chat';
import type { ExportStore } from './export';
import type { MemoryStore } from './memory';
import type { SkillsStore } from './skills';
import { createCommandRunner, rememberPrompt, type CommandRunner } from './commands';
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
  memoryEnabled: true,
  knowledgeEnabled: true,
  agentAutostart: false,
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

function entry(
  id: string,
  shortId: string,
  scope: MemoryEntry['scope'],
  project: string | null,
  text: string,
): MemoryEntry {
  const at = '2026-12-18T10:00:00Z';
  return { id, shortId, scope, project, text, createdAt: at, updatedAt: at };
}

function skill(name: string, description: string, source: SkillSummary['source']): SkillSummary {
  return { name, description, source, path: `/work/app/.harness/skills/${name}` };
}

const HIT = {
  collection: 'docs',
  source: '/work/app/run.md',
  startLine: 3,
  endLine: 12,
  title: null,
  score: 0.614,
  text: 'Порт\n  7431',
};

function failure(code: number, message: string): HarnessFailure {
  return { code, message, harnessCode: String(code) };
}

/** Records what the commands ask of the workspace, the chat and the harness. */
class Fixture {
  readonly actions: string[] = [];
  readonly infos: Omit<InfoEntry, 'kind' | 'key'>[] = [];
  readonly compactions: Compaction[] = [];
  compaction: Compaction = { compacted: false, summarized: false, tokensBefore: 0, tokensAfter: 0 };
  usage: ContextUsage = {
    usedTokens: 8000,
    budgetTokens: 32000,
    percent: 25,
    sections: [],
    instructions: [],
    engine: null,
  };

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
    providers: [
      {
        provider: 'ollama',
        kind: 'ollama',
        displayName: 'Ollama',
        available: true,
        active: true,
        defaultModel: 'q',
      },
      {
        provider: 'work',
        kind: 'openai-compatible',
        displayName: 'Work DeepSeek',
        available: true,
        active: false,
        defaultModel: 'deepseek-v4-pro',
      },
    ],
    contextUsage: null as ContextUsage | null,
    refreshSessions: () => Promise.resolve(),
    refreshProviders: () => Promise.resolve(),
    refreshContext: () => {
      this.actions.push('refreshContext');
      return Promise.resolve();
    },
    resumeSession: (sessionId: string, cwd: string) => {
      this.actions.push(`resume ${sessionId} ${cwd}`);
      if (this.resumeOpens !== null) {
        this.workspace.setState({ session: { ...this.resumeOpens, sessionId, cwd } });
      }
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
    newProjectSession: (path: string) => {
      this.actions.push(`new ${path}`);
      this.workspace.setState({ session: { ...SESSION, sessionId: '0193ffff-0009', cwd: path } });
      return Promise.resolve();
    },
    setMemory: (enabled: boolean) => {
      this.actions.push(`memory ${String(enabled)}`);
      return Promise.resolve();
    },
    setKnowledge: (enabled: boolean) => {
      this.actions.push(`knowledge ${String(enabled)}`);
      const { session } = this.workspace.getState();
      this.workspace.setState({ session: { ...session, knowledgeEnabled: enabled } });
      return Promise.resolve();
    },
    setSettingsOpen: (open: boolean, tab?: string) => {
      this.actions.push(`settings ${String(open)} ${tab ?? ''}`);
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
    send: (text: string, skill?: string) => {
      this.actions.push(`send ${skill ?? '-'} ${text}`);
      return Promise.resolve();
    },
    fork: (text: string) => {
      this.actions.push(`fork ${text}`);
      return Promise.resolve();
    },
    initProject: () => {
      this.actions.push(`init ${this.workspace.getState().session.cwd}`);
      return Promise.resolve();
    },
    notify: (notice: { text: string }) => {
      this.actions.push(`notify ${notice.text}`);
    },
    activeKey: null as string | null,
  }));

  /** What `skills.list` finds on disk; the store keeps what it listed last. */
  onDisk: SkillSummary[] = [skill('review', 'Ревью изменений', 'project')];

  readonly skills = createStore(() => ({
    skills: [] as SkillSummary[],
    error: null as string | null,
    refresh: () => {
      this.actions.push('skills');
      this.skills.setState({ skills: this.onDisk });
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
  /** Session `resumeSession` opens; `null` keeps the current one, as a refused resume does. */
  resumeOpens: SessionState | null = null;
  memoryError: string | null = null;
  readonly memoryEntries: MemoryEntry[] = [
    entry('0193cccc-0001', '0193cccc', 'global', null, 'Отвечай по-русски'),
    entry('0193dddd-0002', '0193dddd', 'project', '/work/app', 'Сборка: ./gradlew build'),
  ];

  readonly memory = createStore(() => ({
    error: null as string | null,
    add: (text: string, project: string | null) => {
      this.actions.push(`remember ${project ?? 'global'} ${text}`);
      return Promise.resolve(entry('0193eeee-0003', '0193eeee', 'global', project, text));
    },
    remove: (id: string) => {
      this.actions.push(`forget ${id}`);
      if (this.memoryError !== null) {
        this.memory.setState({ error: this.memoryError });
        return Promise.resolve(null);
      }
      const known = this.memoryEntries.find((item) => item.shortId.startsWith(id)) ?? null;
      return Promise.resolve({ id: known?.id ?? id, entry: known });
    },
    dismissError: () => {
      this.memory.setState({ error: null });
    },
  }));

  readonly api = {
    session: { compact: () => Promise.resolve(this.compaction) },
    context: { usage: () => Promise.resolve(this.usage) },
    memory: {
      list: ({ cwd }: { cwd?: string }) => {
        this.actions.push(`list ${cwd ?? ''}`);
        return Promise.resolve({ entries: this.memoryEntries });
      },
    },
    knowledge: {
      list: ({ cwd }: { cwd?: string }) => {
        this.actions.push(`collections ${cwd ?? ''}`);
        return Promise.resolve({
          collections: [
            { name: 'docs', scope: 'project', documents: 12, indexing: false, enabled: true },
            { name: 'notes', scope: 'global', documents: 1, indexing: true, enabled: false },
          ],
        });
      },
      search: ({ query, cwd }: { query: string; cwd?: string }) => {
        this.actions.push(`search ${cwd ?? ''} ${query}`);
        return Promise.resolve({ hits: query === 'пусто' ? [] : [HIT] });
      },
      index: ({ collection }: { collection: string }) =>
        collection === 'gone'
          ? // eslint-disable-next-line @typescript-eslint/prefer-promise-reject-errors -- preload rejects with plain HarnessFailure objects
            Promise.reject(failure(300011, 'Коллекция не найдена'))
          : Promise.resolve({ collection, indexed: 2, unchanged: 5, cancelled: false }),
      addSession: ({ sessionId }: { sessionId: string }) =>
        sessionId === 'gone'
          ? // eslint-disable-next-line @typescript-eslint/prefer-promise-reject-errors -- preload rejects with plain HarnessFailure objects
            Promise.reject(failure(300003, 'Сессия не найдена'))
          : Promise.resolve({ collection: 'conversations' }),
    },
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
      this.memory as unknown as MemoryStore,
      this.skills as unknown as SkillsStore,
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
      {
        title: 'Неизвестная команда /frobnicate',
        lines: ['Список команд — /help, навыки — /skills'],
        tone: 'error',
      },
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
      { name: '/mode', argument: 'Accept-Edits' },
      { name: '/mode', argument: 'agent' },
      { name: '/mode', argument: 'yolo' },
      { name: '/think', argument: 'maybe' },
    ];

    // Act
    for (const input of inputs) {
      await runner.run(input);
    }

    // Assert
    expect(fixture.actions).toEqual(['thinking true', 'mode accept-edits', 'mode auto']);
    expect(fixture.infos).toEqual([
      { title: 'Ожидается /mode plan, manual, accept-edits или auto', lines: [], tone: 'error' },
      { title: 'Ожидается /think on или /think off', lines: [], tone: 'error' },
    ]);
  });

  it('/mode auto in a chat is an error and leaves the mode alone', async () => {
    // Arrange
    fixture.workspace.setState({ session: { ...SESSION, cwd: '/home/.harness/chats' } });
    const inputs = [
      { name: '/mode', argument: 'auto' },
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
        title: 'В чате режим «Всё без вопроса» недоступен',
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

  it('/provider asks to switch to a configured provider only', async () => {
    // Arrange
    const known = { name: '/provider', argument: 'Work' };
    const unknown = { name: '/provider', argument: 'openai' };

    // Act
    await runner.run(known);
    await runner.run(unknown);

    // Assert
    expect(fixture.actions).toEqual(['provider work']);
    expect(fixture.infos[0]?.title).toBe('Неизвестный провайдер «openai»');
    expect(fixture.infos[0]?.lines[0]).toBe('Доступны: ollama, work');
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

  it('/fork starts another chat with the message', async () => {
    // Act
    await runner.run({ name: '/fork', argument: 'Расскажи про GraalVM' });
    await runner.run({ name: '/fork', argument: '' });

    // Assert
    expect(fixture.actions).toEqual(['fork Расскажи про GraalVM']);
    expect(fixture.infos.map((item) => item.title)).toEqual([
      'С чего начать новый чат? /fork <сообщение>',
    ]);
  });

  it('/kb lists the collections, switches the session and opens the settings', async () => {
    // Act
    await runner.run({ name: '/kb', argument: '' });
    await runner.run({ name: '/kb', argument: 'OFF' });
    await runner.run({ name: '/kb', argument: 'add docs ./docs' });
    await runner.run({ name: '/kb', argument: 'search' });

    // Assert
    expect(fixture.actions).toEqual([
      'collections /work/app',
      'knowledge false',
      'settings true knowledge',
    ]);
    expect(fixture.infos.map((item) => [item.title, item.tone])).toEqual([
      ['База знаний в этой сессии включена', 'info'],
      ['База знаний в этой сессии выключена', 'info'],
      ['Ожидается /kb, /kb on, /kb off, /kb search <запрос> или /kb index <имя>', 'error'],
    ]);
    expect(fixture.infos[0]?.lines.map((line) => line.replace(/ +/gu, ' '))).toEqual([
      'docs проект документов: 12',
      'notes общая документов: 1, индексируется, поиск выключен',
    ]);
  });

  it('/kb search shows the fragments', async () => {
    // Act
    await runner.run({ name: '/kb', argument: 'search какой  порт?' });
    await runner.run({ name: '/kb', argument: 'search пусто' });

    // Assert
    expect(fixture.actions).toEqual(['search /work/app какой  порт?', 'search /work/app пусто']);
    expect(fixture.infos).toEqual([
      {
        title: 'Найдено фрагментов: 1',
        lines: ['0.61 [docs] /work/app/run.md:3-12', '     Порт 7431'],
        tone: 'info',
      },
      { title: 'В базе знаний ничего не найдено', lines: [], tone: 'info' },
    ]);
  });

  it('/kb index reports the outcome over the feed', async () => {
    // Act
    await runner.run({ name: '/kb', argument: 'index docs' });
    await runner.run({ name: '/kb', argument: 'index gone' });

    // Assert
    expect(fixture.actions).toEqual([
      'notify Индексирую коллекцию docs…',
      'notify docs: проиндексировано документов: 2, без изменений: 5',
      'notify Индексирую коллекцию gone…',
      'notify База знаний: Коллекция не найдена',
    ]);
  });

  it('/memory lists what the session sees and switches the session', async () => {
    // Act
    await runner.run({ name: '/memory', argument: '' });
    await runner.run({ name: '/memory', argument: 'OFF' });
    await runner.run({ name: '/memory', argument: 'export' });
    await runner.run({ name: '/memory', argument: 'maybe' });

    // Assert
    expect(fixture.actions).toEqual(['list /work/app', 'memory false', 'settings true memory']);
    expect(fixture.infos).toEqual([
      {
        title: 'Память (2), в этой сессии включена',
        lines: [
          '[0193cccc] общая   Отвечай по-русски',
          '[0193dddd] проект  Сборка: ./gradlew build',
        ],
        tone: 'info',
      },
      { title: 'Память в этой сессии выключена', lines: [], tone: 'info' },
      {
        title: 'Ожидается /memory, /memory on, /memory off или /memory export',
        lines: [],
        tone: 'error',
      },
    ]);
  });

  it('/remember saves a global fact or, with --project, one for the project', async () => {
    // Act
    await runner.run({ name: '/remember', argument: 'Тесты по AAA' });
    await runner.run({ name: '/remember', argument: '--project Порт 8080' });
    await runner.run({ name: '/remember', argument: '--project' });

    // Assert
    expect(fixture.actions).toEqual([
      'remember global Тесты по AAA',
      'remember /work/app Порт 8080',
    ]);
    expect(fixture.infos.map((info) => [info.title, info.tone])).toEqual([
      ['Запомнено [0193eeee]: Тесты по AAA', 'info'],
      ['Запомнено [0193eeee]: Порт 8080', 'info'],
      ['Что запомнить? /remember [--project] <текст>', 'error'],
    ]);
  });

  it('/remember --project in a chat is refused', async () => {
    // Arrange
    fixture.workspace.setState({ session: { ...SESSION, cwd: '/home/.harness/chats' } });

    // Act
    await runner.run({ name: '/remember', argument: '--project Порт 8080' });

    // Assert
    expect(fixture.actions).toEqual([]);
    expect(fixture.infos[0]?.title).toBe('В чате нет проекта');
  });

  it('/forget names the forgotten fact and reports a refusal', async () => {
    // Act
    await runner.run({ name: '/forget', argument: '0193dd' });
    fixture.memoryError = 'Запись памяти nope не найдена';
    await runner.run({ name: '/forget', argument: 'nope' });

    // Assert
    expect(fixture.infos).toEqual([
      { title: 'Забыто: Сборка: ./gradlew build', lines: [], tone: 'info' },
      { title: 'Запись памяти nope не найдена', lines: [], tone: 'error' },
    ]);
    expect(fixture.memory.getState().error).toBeNull();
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
        lines: [`${'Чтение файлов (read_file)'.padEnd(44)} Read a UTF-8 text file.`],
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

  it('calls a skill by its name, listing the skills again for one added on disk', async () => {
    // Arrange
    const input = { name: '/review', argument: 'src/main' };

    // Act
    await runner.run(input);

    // Assert
    expect(fixture.actions).toEqual(['skills', 'send review src/main']);
    expect(fixture.infos).toEqual([]);
  });

  it('/skill calls a skill whose name a built-in command takes', async () => {
    // Arrange
    fixture.onDisk = [skill('init', 'Свой init', 'global')];
    const input = { name: '/skill', argument: 'init  --fast' };
    const empty = { name: '/skill', argument: '' };

    // Act
    await runner.run(input);
    await runner.run(empty);

    // Assert
    expect(fixture.actions).toEqual(['send init --fast']);
    expect(fixture.infos.map((info) => info.tone)).toEqual(['error']);
  });

  it('/skills lists name, source and the first sentence of the description', async () => {
    // Arrange
    fixture.onDisk = [
      skill('commit-message', 'Пишет сообщение коммита. Формат Conventional Commits.', 'global'),
      skill('review', 'Ревью изменений', 'project'),
    ];
    const input = { name: '/skills', argument: '' };

    // Act
    await runner.run(input);

    // Assert
    expect(fixture.infos).toEqual([
      {
        title: 'Skills (2)',
        lines: [
          `${'/commit-message'.padEnd(24)} общий   Пишет сообщение коммита.`,
          `${'/review'.padEnd(24)} проект  Ревью изменений`,
        ],
        tone: 'info',
      },
    ]);
  });

  it('/init runs in a project and is refused in a chat', async () => {
    // Arrange
    const input = { name: '/init', argument: '' };

    // Act
    await runner.run(input);
    fixture.workspace.setState({ session: { ...SESSION, cwd: '/home/.harness/chats' } });
    await runner.run(input);

    // Assert
    expect(fixture.actions).toEqual(['init /work/app']);
    expect(fixture.infos.map((info) => [info.title, info.tone])).toEqual([
      ['/init — только в проекте', 'error'],
    ]);
  });

  it('/init status lists the rules files with their size', async () => {
    // Arrange
    fixture.usage = {
      ...fixture.usage,
      instructions: [
        { scope: 'global', path: '/home/.harness/INIT.md', chars: 1200, truncated: false },
        { scope: 'project', path: '/work/app/INIT.md', chars: 9000, truncated: true },
      ],
    };
    const input = { name: '/init', argument: 'status' };

    // Act
    await runner.run(input);

    // Assert
    expect(fixture.infos).toEqual([
      {
        title: 'Правила (2)',
        lines: [
          'общие   /home/.harness/INIT.md — 1\u00a0200 симв.',
          'проект  /work/app/INIT.md — 9\u00a0000 симв., обрезан по лимиту',
        ],
        tone: 'info',
      },
    ]);
    expect(fixture.workspace.getState().contextUsage).toBe(fixture.usage);
  });

  it('initProject opens a session of another project first, and waits for a running turn', async () => {
    // Arrange
    const project = '/work/other';

    // Act
    await runner.initProject(project);
    fixture.chat.setState({ activeKey: 'turn-1' });
    await runner.initProject('/work/app');

    // Assert
    expect(fixture.actions).toEqual([
      'new /work/other',
      'init /work/other',
      'notify Дождитесь конца хода',
    ]);
  });

  it('adds a session to the knowledge base and reports a refusal', async () => {
    // Act
    await runner.addSessionToKnowledge('s1');
    await runner.addSessionToKnowledge('gone');

    // Assert
    expect(fixture.actions).toEqual([
      'notify Добавляю сессию в базу знаний…',
      'notify Сессия в базе знаний, коллекция conversations',
      'notify Добавляю сессию в базу знаний…',
      'notify База знаний: Сессия не найдена',
    ]);
  });

  it('rememberSession opens the session, turns its memory on and asks for memory_save', async () => {
    // Arrange
    fixture.resumeOpens = { ...SESSION, memoryEnabled: false };

    // Act
    await runner.rememberSession('0193bbbb-0002', '/work/app');

    // Assert
    expect(fixture.actions).toEqual([
      'resume 0193bbbb-0002 /work/app',
      'memory true',
      `send - ${rememberPrompt(true)}`,
    ]);
  });

  it('rememberSession of a chat asks for global facts only', async () => {
    // Arrange
    const chats = '/home/.harness/chats';
    fixture.resumeOpens = SESSION;

    // Act
    await runner.rememberSession('0193bbbb-0002', chats);

    // Assert
    expect(fixture.actions).toEqual([
      `resume 0193bbbb-0002 ${chats}`,
      `send - ${rememberPrompt(false)}`,
    ]);
    expect(rememberPrompt(false)).not.toContain('project');
  });

  it('rememberSession refuses a model without tools, a running turn and a refused resume', async () => {
    // Arrange
    fixture.resumeOpens = { ...SESSION, toolsSupported: false };

    // Act
    await runner.rememberSession('0193bbbb-0002', '/work/app');
    fixture.resumeOpens = null;
    await runner.rememberSession('0193bbbc-0003', '/work/app');
    fixture.chat.setState({ activeKey: 'turn-1' });
    await runner.rememberSession('0193bbbb-0002', '/work/app');

    // Assert
    expect(fixture.actions).toEqual([
      'resume 0193bbbb-0002 /work/app',
      'resume 0193bbbc-0003 /work/app',
      'notify Дождитесь конца хода',
    ]);
    expect(fixture.infos).toEqual([
      {
        title: 'Запомнить: модель не умеет вызывать инструменты',
        lines: ['qwen3.5:27b не может вызвать memory_save; выберите модель с поддержкой tools'],
        tone: 'error',
      },
    ]);
  });
});
