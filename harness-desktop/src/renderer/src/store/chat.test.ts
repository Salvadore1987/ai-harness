import { beforeEach, describe, expect, it } from 'vitest';
import { createStore } from 'zustand/vanilla';
import type { HarnessApi, HarnessFailure } from '@shared/api';
import type {
  ApprovalRequest,
  HistoryMessage,
  NotificationMap,
  NotificationMethod,
  ProjectInitResult,
  SessionState,
} from '@shared/protocol';
import type { AssistantEntry } from '../lib/chat';
import { createChatStore, type ChatStore } from './chat';
import type { WorkspaceState, WorkspaceStore } from './workspace';

type Listener = (params: never) => void;

/** Harness double: records requests and lets the test emit notifications. */
class FakeHarness {
  readonly listeners = new Map<string, Set<Listener>>();
  readonly sent: string[] = [];
  readonly sentFiles: (string[] | undefined)[] = [];
  readonly cancelled: string[] = [];
  readonly copied: string[] = [];
  readonly answers: object[] = [];
  /** Answer of `approval.respond`; `null` — the request fails. */
  accepted: boolean | null = true;
  history = new Map<string, HistoryMessage[]>();
  /** Records of agents by the id of their call. */
  agentHistory = new Map<string, HistoryMessage[]>();
  saveDialogPath: string | null = '/project/answer.md';
  saved: string[] = [];
  /** Resolves `turn.send` only when the test calls it. */
  releaseSend: (() => void) | null = null;
  holdSend = false;
  inits = 0;
  /** Answer of `project.init`; by default an agent turn with the next id. */
  initResult: ProjectInitResult | null = null;
  private nextTurn = 1;

  emit<M extends NotificationMethod>(method: M, params: NotificationMap[M]): void {
    for (const listener of this.listeners.get(method) ?? []) {
      (listener as (value: NotificationMap[M]) => void)(params);
    }
  }

  readonly api = {
    on: (method: string, callback: Listener) => {
      const set = this.listeners.get(method) ?? new Set<Listener>();
      set.add(callback);
      this.listeners.set(method, set);
      return () => set.delete(callback);
    },
    turn: {
      send: async ({ text, skill, files }: { text: string; skill?: string; files?: string[] }) => {
        this.sentFiles.push(files);
        this.sent.push(skill === undefined ? text : `${skill}: ${text}`);
        const turnId = `t${String(this.nextTurn++)}`;
        if (this.holdSend) {
          await new Promise<void>((resolve) => {
            this.releaseSend = resolve;
          });
        }
        return { turnId };
      },
      cancel: ({ turnId }: { turnId: string }) => {
        this.cancelled.push(turnId);
        return Promise.resolve({ cancelled: true });
      },
    },
    approval: {
      respond: (params: object) => {
        this.answers.push(params);
        return this.accepted === null
          ? // eslint-disable-next-line @typescript-eslint/prefer-promise-reject-errors -- preload rejects with plain HarnessFailure objects
            Promise.reject(failure(-32603, 'Сбой'))
          : Promise.resolve({ accepted: this.accepted });
      },
    },
    project: {
      init: () => {
        this.inits++;
        return Promise.resolve(
          this.initResult ?? { ...INIT, turnId: `t${String(this.nextTurn++)}` },
        );
      },
    },
    session: {
      history: ({ sessionId }: { sessionId: string }) => {
        const messages = this.history.get(sessionId);
        if (messages === undefined) {
          // eslint-disable-next-line @typescript-eslint/prefer-promise-reject-errors -- preload rejects with plain HarnessFailure objects
          return Promise.reject(failure(300003, 'Сессия не найдена'));
        }
        return Promise.resolve({ messages });
      },
      agentHistory: ({ subagentId }: { subagentId: string }) => {
        const messages = this.agentHistory.get(subagentId);
        return messages === undefined
          ? // eslint-disable-next-line @typescript-eslint/prefer-promise-reject-errors -- preload rejects with plain HarnessFailure objects
            Promise.reject(failure(-32603, 'Сбой'))
          : Promise.resolve({ messages });
      },
    },
    answer: {
      save: ({ path }: { path: string }) => {
        this.saved.push(path);
        return Promise.resolve({ file: path, characters: 1234 });
      },
    },
    dialog: { saveFile: () => Promise.resolve(this.saveDialogPath) },
    clipboard: {
      writeText: (text: string) => {
        this.copied.push(text);
        return Promise.resolve();
      },
    },
  };
}

const INIT: ProjectInitResult = {
  turnId: null,
  outcome: 'agent_turn',
  path: '/project/INIT.md',
};

function failure(code: number, message: string): HarnessFailure {
  return { code, message, harnessCode: String(code) };
}

function sessionState(sessionId: string): SessionState {
  return {
    sessionId,
    title: null,
    cwd: '/project',
    provider: 'ollama',
    model: 'qwen3.5:27b',
    mode: 'manual',
    thinkingEnabled: true,
    thinkingSupported: true,
    toolsSupported: true,
    memoryEnabled: true,
    knowledgeEnabled: true,
    agentAutostart: false,
  };
}

/** Only what the chat reads from the workspace. */
function fakeWorkspace(): { store: WorkspaceStore; refreshes: () => number } {
  let refreshes = 0;
  let nextSession = 2;
  const store = createStore(() => ({
    session: sessionState('s1'),
    connected: true,
    refreshSessions: () => {
      refreshes++;
      return Promise.resolve();
    },
    refreshContext: () => Promise.resolve(),
    chatsDirectory: '/chats',
    newChat: () => open('/chats'),
    newProjectSession: (cwd: string) => open(cwd),
  }));
  const open = (cwd: string) => {
    const id = `s${String(nextSession++)}`;
    store.setState({ session: { ...sessionState(id), cwd } });
    return Promise.resolve();
  };
  return {
    store: store as unknown as WorkspaceStore,
    refreshes: () => refreshes,
  };
}

const flush = () => new Promise((resolve) => setTimeout(resolve, 0));

function assistant(chat: ChatStore, index = -1): AssistantEntry {
  const entries = chat.getState().entries.filter((entry) => entry.kind === 'assistant');
  const entry = entries.at(index);
  if (entry === undefined) {
    throw new Error('no assistant entry');
  }
  return entry;
}

describe('chat store', () => {
  let harness: FakeHarness;
  let workspace: ReturnType<typeof fakeWorkspace>;
  let chat: ChatStore;

  beforeEach(async () => {
    harness = new FakeHarness();
    workspace = fakeWorkspace();
    chat = createChatStore(harness.api as unknown as HarnessApi, workspace.store);
    await flush();
  });

  it('assembles a streamed turn into one entry', async () => {
    // Arrange
    await chat.getState().send('  Объясни @README.md  ');

    // Act
    harness.emit('turn.thinking', { turnId: 't1', text: 'Хм' });
    harness.emit('turn.content', { turnId: 't1', text: 'Это ' });
    harness.emit('turn.toolCall', {
      turnId: 't1',
      callId: 'c1',
      name: 'read_file',
      arguments: '{"path":"README.md"}',
    });
    harness.emit('turn.toolResult', {
      turnId: 't1',
      callId: 'c1',
      name: 'read_file',
      ok: true,
      output: '# Harness',
      truncated: false,
      durationMs: 3,
    });
    harness.emit('turn.content', { turnId: 't1', text: 'проект.' });
    harness.emit('turn.complete', {
      turnId: 't1',
      status: 'completed',
      promptTokens: 10,
      completionTokens: 5,
      durationMs: 1200,
    });

    // Assert
    expect(harness.sent).toEqual(['Объясни @README.md']);
    const entry = assistant(chat);
    expect(entry).toMatchObject({ turnId: 't1', phase: 'completed', durationMs: 1200 });
    expect(entry.finishedAt).not.toBeNull();
    expect(entry.blocks.map((block) => block.type)).toEqual(['thinking', 'text', 'tool', 'text']);
    expect(chat.getState().activeKey).toBeNull();
    expect(workspace.refreshes()).toBe(1);
  });

  it('puts the work of agents into the cards of their calls, nested ones too', async () => {
    // Arrange
    await chat.getState().send('Проверь');
    const lead = { turnId: 't1', subagentId: 'a1', agent: 'lead' };
    const reader = { turnId: 't1', subagentId: 'a3', parentSubagentId: 'a1', agent: 'reader' };
    const run = (agent: string) => ({
      name: 'agent_run',
      arguments: JSON.stringify({ agent, task: 'проверь' }),
    });

    // Act: two agents at a time, the first calls a third one
    harness.emit('turn.toolCall', { turnId: 't1', callId: 'a1', ...run('lead') });
    harness.emit('turn.toolCall', { turnId: 't1', callId: 'a2', ...run('writer') });
    harness.emit('turn.agentWaiting', {
      turnId: 't1',
      subagentId: 'a2',
      agent: 'writer',
      writer: 'lead',
    });
    harness.emit('turn.thinking', { ...lead, text: 'хм' });
    harness.emit('turn.toolCall', { ...lead, callId: 'a3', ...run('reader') });
    harness.emit('turn.content', { ...reader, text: 'про' });
    harness.emit('turn.content', { ...reader, text: 'чёл' });
    harness.emit('turn.toolCall', { ...reader, callId: 'c1', name: 'grep', arguments: '{}' });
    const [first, second] = assistant(chat).blocks;
    harness.emit('turn.complete', {
      turnId: 't1',
      status: 'cancelled',
      promptTokens: 0,
      completionTokens: 0,
      durationMs: 1,
    });

    // Assert
    expect(first).toMatchObject({
      callId: 'a1',
      agent: {
        blocks: [
          { type: 'thinking', text: 'хм' },
          { callId: 'a3', agent: { blocks: [{ type: 'text', text: 'прочёл' }, { callId: 'c1' }] } },
        ],
      },
    });
    expect(second).toMatchObject({ callId: 'a2', agent: { blocks: [], writer: 'lead' } });
    // Nothing runs after the turn, at any depth.
    expect(assistant(chat).blocks).toHaveLength(2);
    expect(JSON.stringify(assistant(chat).blocks)).not.toContain('"result":null');
  });

  it('loads the stored work of an agent, and shows none when it cannot be read', async () => {
    // Arrange
    const message = {
      toolCalls: [],
      toolCallId: null,
      toolName: null,
      toolError: false,
      status: null,
    };
    harness.agentHistory.set('a1', [
      { ...message, role: 'user', content: 'задача' },
      { ...message, role: 'assistant', content: 'готово', status: 'completed' },
    ]);

    // Act
    const work = await chat.getState().agentWork('a1');
    const failed = await chat.getState().agentWork('broken');

    // Assert
    expect(work).toEqual([{ type: 'text', text: 'готово' }]);
    expect(failed).toEqual([]);
    expect(chat.getState().notice).toEqual({ tone: 'error', text: 'Сбой' });
  });

  it('shows a memory change of the model inside the running turn, or as a note after it', async () => {
    // Arrange
    const fact = {
      id: '0193cccc-0001',
      shortId: '0193cccc',
      scope: 'global' as const,
      project: null,
      text: 'Тесты по AAA',
      createdAt: '2026-12-18T10:00:00Z',
      updatedAt: '2026-12-18T10:00:00Z',
    };
    await chat.getState().send('Запомни: тесты по AAA');

    // Act
    harness.emit('turn.content', { turnId: 't1', text: 'Запомнил.' });
    harness.emit('memory.changed', { entry: fact, action: 'saved' });
    harness.emit('turn.complete', {
      turnId: 't1',
      status: 'completed',
      promptTokens: 1,
      completionTokens: 1,
      durationMs: 1,
    });
    harness.emit('memory.changed', { entry: fact, action: 'forgotten' });

    // Assert
    expect(assistant(chat).blocks.at(-1)).toEqual({ type: 'memory', action: 'saved', entry: fact });
    expect(chat.getState().entries.at(-1)).toMatchObject({
      kind: 'info',
      title: 'Забыто: Тесты по AAA',
    });
  });

  const askForChat = (turnId: string, status: 'completed' | 'cancelled' = 'completed') => {
    harness.emit('turn.toolCall', {
      turnId,
      callId: 'c1',
      name: 'chat_create',
      arguments: '{"message":"Расскажи про GraalVM"}',
    });
    harness.emit('turn.toolResult', {
      turnId,
      callId: 'c1',
      name: 'chat_create',
      ok: true,
      output: 'The new chat opens when this answer ends.',
      truncated: false,
      durationMs: 1,
    });
    harness.emit('turn.complete', {
      turnId,
      status,
      promptTokens: 1,
      completionTokens: 1,
      durationMs: 1,
    });
  };

  it('opens the chat the model asked for and sends its message, but only once in a row', async () => {
    // Arrange
    await chat.getState().send('Создай чат про GraalVM');

    // Act
    askForChat('t1');
    await flush();
    const opened = workspace.store.getState().session;
    askForChat('t2');
    await flush();

    // Assert
    expect(opened).toMatchObject({ sessionId: 's2', cwd: '/project' });
    expect(harness.sent).toEqual(['Создай чат про GraalVM', 'Расскажи про GraalVM']);
    expect(workspace.store.getState().session?.sessionId).toBe('s2');
    expect(chat.getState().entries.at(-1)).toMatchObject({ title: 'Новый чат не открыт' });
  });

  it('does not open a chat after a cancelled turn', async () => {
    // Arrange
    await chat.getState().send('Создай чат');

    // Act
    askForChat('t1', 'cancelled');
    await flush();

    // Assert
    expect(harness.sent).toEqual(['Создай чат']);
  });

  it('fork opens a chat from a chat, and nothing is sent when it was not opened', async () => {
    // Arrange
    workspace.store.setState({ session: { ...sessionState('c1'), cwd: '/chats' } });

    // Act
    await chat.getState().fork('Тема');
    const opened = workspace.store.getState().session;
    workspace.store.setState({ newChat: () => Promise.resolve() });
    harness.emit('turn.complete', {
      turnId: 't1',
      status: 'completed',
      promptTokens: 1,
      completionTokens: 1,
      durationMs: 1,
    });
    await chat.getState().fork('Другая');

    // Assert
    expect(opened?.cwd).toBe('/chats');
    expect(harness.sent).toEqual(['Тема']);
  });

  describe('questions of the harness', () => {
    const question: ApprovalRequest = {
      turnId: 't1',
      approvalId: 'a1',
      name: 'run_command',
      arguments: '{"command":"ls"}',
      reason: 'mode',
      alwaysRule: 'run_command(ls)',
    };

    it('shows the question of the running turn and sends the answer', async () => {
      // Arrange
      await chat.getState().send('посмотри');
      harness.emit('approval.requested', { ...question, turnId: 'other' });
      const foreign = chat.getState().approval;
      harness.emit('approval.requested', question);
      const asked = chat.getState().approval;

      // Act
      await chat.getState().answerApproval('reject', ' не надо ');

      // Assert
      expect(foreign).toBeNull();
      expect(asked).toEqual(question);
      expect(harness.answers).toEqual([{ approvalId: 'a1', answer: 'reject', comment: 'не надо' }]);
      expect(chat.getState().approval).toBeNull();
    });

    it('drops the question when the turn ends or the connection is lost', async () => {
      // Arrange
      await chat.getState().send('посмотри');
      harness.emit('approval.requested', question);

      // Act
      harness.emit('turn.complete', {
        turnId: 't1',
        status: 'cancelled',
        promptTokens: 0,
        completionTokens: 0,
        durationMs: 1,
      });
      const afterCancel = chat.getState().approval;
      await chat.getState().send('ещё раз');
      harness.emit('approval.requested', { ...question, turnId: 't2' });
      workspace.store.setState({ connected: false });

      // Assert
      expect(afterCancel).toBeNull();
      expect(chat.getState().approval).toBeNull();
    });

    it('keeps the question when the answer could not be sent, reports a closed one', async () => {
      // Arrange
      await chat.getState().send('посмотри');
      harness.emit('approval.requested', question);
      harness.accepted = null;

      // Act
      await chat.getState().answerApproval('allow');
      const afterFailure = chat.getState().approval;
      harness.accepted = false;
      await chat.getState().answerApproval('allow');

      // Assert
      expect(afterFailure).toEqual(question);
      expect(chat.getState().approval).toBeNull();
      expect(chat.getState().notice?.text).toContain('Вопрос уже закрыт');
    });

    it('follows the mode an approved plan chose', () => {
      // Act
      harness.emit('session.modeChanged', { mode: 'accept-edits' });

      // Assert
      expect(workspace.store.getState().session?.mode).toBe('accept-edits');
    });
  });

  it('accepts notifications that overtake the turn.send response', async () => {
    // Arrange
    harness.holdSend = true;
    const sending = chat.getState().send('hi');
    await flush();

    // Act
    harness.emit('turn.content', { turnId: 't1', text: 'Привет' });
    harness.releaseSend?.();
    await sending;

    // Assert
    expect(chat.getState().activeTurnId).toBe('t1');
    expect(assistant(chat).blocks).toEqual([{ type: 'text', text: 'Привет' }]);
  });

  it('ignores notifications of another turn', async () => {
    // Arrange
    await chat.getState().send('hi');

    // Act
    harness.emit('turn.content', { turnId: 'old', text: 'stale' });

    // Assert
    expect(assistant(chat).blocks).toEqual([]);
  });

  it('cancels the turn, also when asked before its id is known', async () => {
    // Arrange
    harness.holdSend = true;
    const sending = chat.getState().send('long');
    await flush();

    // Act
    await chat.getState().cancel();
    harness.releaseSend?.();
    await sending;
    harness.emit('turn.complete', {
      turnId: 't1',
      status: 'cancelled',
      promptTokens: 0,
      completionTokens: 0,
      durationMs: 10,
    });

    // Assert
    expect(harness.cancelled).toEqual(['t1']);
    expect(assistant(chat).phase).toBe('cancelled');
  });

  it('marks the turn failed on turn.error and settles running tools', async () => {
    // Arrange
    await chat.getState().send('do it');
    harness.emit('turn.toolCall', {
      turnId: 't1',
      callId: 'c1',
      name: 'run_command',
      arguments: '{}',
    });

    // Act
    harness.emit('turn.error', { turnId: 't1', code: 200001, message: 'Превышен лимит' });

    // Assert
    const entry = assistant(chat);
    expect(entry).toMatchObject({ phase: 'failed', error: 'Превышен лимит' });
    expect(entry.blocks[0]).toMatchObject({ result: { ok: false } });
    expect(chat.getState().activeKey).toBeNull();
  });

  it('does not send a second request while a turn runs', async () => {
    // Arrange
    await chat.getState().send('first');

    // Act
    await chat.getState().send('second');

    // Assert
    expect(harness.sent).toEqual(['first']);
  });

  it('puts a compaction note into the feed', async () => {
    // Arrange
    await chat.getState().send('q');

    // Act
    harness.emit('session.compacted', {
      compacted: true,
      summarized: false,
      tokensBefore: 9000,
      tokensAfter: 3000,
    });

    // Assert
    expect(chat.getState().entries.at(-1)).toMatchObject({ kind: 'compaction' });
  });

  it('retries the request of an answer', async () => {
    // Arrange
    await chat.getState().send('again?');
    harness.emit('turn.complete', {
      turnId: 't1',
      status: 'completed',
      promptTokens: 0,
      completionTokens: 0,
      durationMs: 1,
    });

    // Act
    await chat.getState().retry(assistant(chat).key);

    // Assert
    expect(harness.sent).toEqual(['again?', 'again?']);
  });

  it('sends the attached files, shows their names and sends them again on a retry', async () => {
    // Arrange
    await chat.getState().send('Разбери', undefined, ['/home/me/notes.md']);
    harness.emit('turn.error', { turnId: 't1', code: -32602, message: 'Сбой' });

    // Act
    await chat.getState().retry(assistant(chat).key);

    // Assert
    expect(harness.sentFiles).toEqual([['/home/me/notes.md'], ['/home/me/notes.md']]);
    expect(chat.getState().entries[0]).toMatchObject({ text: 'Разбери', files: ['notes.md'] });
  });

  it('sends a skill call with its arguments and shows it as a command', async () => {
    // Arrange
    const arguments_ = '  src/main ';

    // Act
    await chat.getState().send(arguments_, 'review');
    harness.emit('turn.complete', {
      turnId: 't1',
      status: 'completed',
      promptTokens: 0,
      completionTokens: 0,
      durationMs: 1,
    });
    await chat.getState().send('', 'commit-message');

    // Assert
    expect(harness.sent).toEqual(['review: src/main', 'commit-message: ']);
    const shown = chat
      .getState()
      .entries.filter((entry) => entry.kind === 'user')
      .map((entry) => entry.text);
    expect(shown).toEqual(['/review src/main', '/commit-message']);
  });

  it('retries a skill call as the same call', async () => {
    // Arrange
    await chat.getState().send('src', 'review');
    harness.emit('turn.complete', {
      turnId: 't1',
      status: 'completed',
      promptTokens: 0,
      completionTokens: 0,
      durationMs: 1,
    });

    // Act
    await chat.getState().retry(assistant(chat).key);

    // Assert
    expect(harness.sent).toEqual(['review: src', 'review: src']);
  });

  it('shows the /init agent turn as an answer and retries it as /init', async () => {
    // Arrange
    await chat.getState().initProject();
    harness.emit('turn.content', { turnId: 't1', text: 'INIT.md записан' });
    harness.emit('turn.complete', {
      turnId: 't1',
      status: 'completed',
      promptTokens: 0,
      completionTokens: 0,
      durationMs: 1,
    });

    // Act
    await chat.getState().retry(assistant(chat).key);

    // Assert
    expect(harness.inits).toBe(2);
    expect(harness.sent).toEqual([]);
    const first = chat.getState().entries.slice(0, 2);
    expect(first.map((entry) => entry.kind)).toEqual(['user', 'assistant']);
    expect(first[0]).toMatchObject({ text: '/init', request: { kind: 'init' } });
    expect(assistant(chat, 0)).toMatchObject({ turnId: 't1', phase: 'completed' });
  });

  it('notes /init without a turn when the model has no tools', async () => {
    // Arrange
    harness.initResult = { ...INIT, outcome: 'template_created' };

    // Act
    await chat.getState().initProject();

    // Assert
    const entries = chat.getState().entries;
    expect(entries.map((entry) => entry.kind)).toEqual(['user', 'info']);
    expect(entries[1]).toMatchObject({ title: 'Создан шаблон /project/INIT.md', tone: 'info' });
    expect(chat.getState().activeKey).toBeNull();
  });

  it('loads the history of a resumed session and resets on a new one', async () => {
    // Arrange
    harness.history.set('s2', [
      {
        role: 'user',
        content: 'old',
        toolCalls: [],
        toolCallId: null,
        toolName: null,
        toolError: false,
        status: null,
      },
      {
        role: 'assistant',
        content: 'answer',
        toolCalls: [],
        toolCallId: null,
        toolName: null,
        toolError: false,
        status: 'completed',
      },
    ]);

    // Act
    workspace.store.setState({ session: sessionState('s2') });
    await flush();
    const resumed = chat.getState().entries.map((entry) => entry.kind);
    workspace.store.setState({ session: sessionState('s3') });
    await flush();

    // Assert
    expect(resumed).toEqual(['user', 'assistant']);
    expect(chat.getState()).toMatchObject({ sessionId: 's3', entries: [], notice: null });
  });

  it('fails the running turn when the harness goes away', async () => {
    // Arrange
    await chat.getState().send('q');

    // Act
    workspace.store.setState({ connected: false } as Partial<WorkspaceState>);

    // Assert
    expect(assistant(chat)).toMatchObject({ phase: 'failed' });
    expect(chat.getState().activeKey).toBeNull();
  });

  it('saves the latest answer to the chosen file', async () => {
    // Arrange
    harness.saveDialogPath = '/project/out/answer.md';

    // Act
    await chat.getState().saveAnswer();

    // Assert
    expect(harness.saved).toEqual(['/project/out/answer.md']);
    expect(chat.getState().notice).toMatchObject({ tone: 'info' });
  });

  it('does nothing when the save dialog is cancelled', async () => {
    // Arrange
    harness.saveDialogPath = null;

    // Act
    await chat.getState().saveAnswer();

    // Assert
    expect(harness.saved).toEqual([]);
    expect(chat.getState().notice).toBeNull();
  });

  it('saves to a path given by /save without the dialog, relative to the project', async () => {
    // Arrange
    harness.saveDialogPath = null;

    // Act
    await chat.getState().saveAnswer('notes/a.md');
    await chat.getState().saveAnswer('/tmp/b.md');

    // Assert
    expect(harness.saved).toEqual(['/project/notes/a.md', '/tmp/b.md']);
  });

  it('adds slash command output to the feed', () => {
    // Arrange
    const lines = ['● ollama', '○ anthropic'];

    // Act
    chat.getState().addInfo('Провайдеры', lines);

    // Assert
    expect(chat.getState().entries.at(-1)).toMatchObject({
      kind: 'info',
      tone: 'info',
      title: 'Провайдеры',
      lines,
    });
  });

  it('copies the answer text without thinking and tools', async () => {
    // Arrange
    await chat.getState().send('q');
    harness.emit('turn.thinking', { turnId: 't1', text: 'secret' });
    harness.emit('turn.content', { turnId: 't1', text: 'Ответ' });

    // Act
    const copied = await chat.getState().copyAnswer(assistant(chat).key);

    // Assert
    expect(copied).toBe(true);
    expect(harness.copied).toEqual(['Ответ']);
  });
});
