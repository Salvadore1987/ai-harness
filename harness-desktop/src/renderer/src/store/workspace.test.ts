import { beforeEach, describe, expect, it } from 'vitest';
import type { HarnessApi, HarnessFailure } from '@shared/api';
import { defaultPrefs, type Prefs } from '@shared/prefs';
import type {
  InitializeResult,
  Mode,
  Provider,
  ProviderSummary,
  SessionState,
  SessionSummary,
} from '@shared/protocol';
import {
  contextCwd,
  contextSessions,
  createWorkspaceStore,
  isChatContext,
  isChatSession,
  rightPanelShown,
  type WorkspaceStore,
} from './workspace';

const CHATS = '/home/.harness/chats';

/** In-memory harness: sessions per directory, the current one, saved prefs. */
class FakeHarness {
  readonly stored = new Map<string, SessionSummary[]>();
  current: SessionState | null = null;
  savedPrefs: Prefs[] = [];
  pickedDirectory: string | null = null;
  /** Whether the model can call tools: a project gets `chat` without them. */
  tools = true;
  calls: string[] = [];
  /** `memory` of every `session.start`, in order. */
  memoryFlags: (boolean | undefined)[] = [];
  knowledgeFlags: (boolean | undefined)[] = [];
  chats: string | null = CHATS;
  usageCalls = 0;
  private nextId = 1;

  private requireCurrent(): SessionState {
    if (this.current === null) {
      throw new Error('no session');
    }
    return this.current;
  }

  store(cwd: string, sessionId: string, title: string): void {
    const list = this.stored.get(cwd) ?? [];
    list.unshift({
      sessionId,
      title,
      provider: 'ollama',
      model: 'qwen3.5:27b',
      createdAt: '2026-12-17T10:00:00Z',
      messageCount: 2,
    });
    this.stored.set(cwd, list);
  }

  private state(cwd: string, sessionId: string, title: string | null, mode: Mode): SessionState {
    return {
      sessionId,
      title,
      cwd,
      provider: 'ollama',
      model: 'qwen3.5:27b',
      mode,
      thinkingEnabled: false,
      thinkingSupported: true,
      toolsSupported: this.tools,
      memoryEnabled: true,
      knowledgeEnabled: true,
      agentAutostart: false,
    };
  }

  /** Like the harness, a session starts in `manual` in a project and in `chat` elsewhere. */
  private mode(cwd: string): Mode {
    return cwd !== CHATS && this.tools ? 'manual' : 'chat';
  }

  /** What `provider.list` answers. */
  providers: readonly Partial<ProviderSummary>[] = [
    { provider: 'ollama', available: true, active: true, defaultModel: 'q' },
  ];

  /** Values of `agent.parallel.set`. */
  readonly parallel: number[] = [];

  readonly api = {
    session: {
      start: ({
        cwd,
        provider,
        model,
        memory,
        knowledge,
        agentAutostart,
      }: {
        cwd: string;
        provider?: Provider;
        model?: string;
        memory?: boolean;
        knowledge?: boolean;
        agentAutostart?: boolean;
      }) => {
        this.knowledgeFlags.push(knowledge);
        this.memoryFlags.push(memory);
        this.calls.push(
          [`start ${cwd}`, provider, model].filter((part) => part !== undefined).join(' '),
        );
        if (model === 'gone') {
          // eslint-disable-next-line @typescript-eslint/prefer-promise-reject-errors -- preload rejects with plain HarnessFailure objects
          return Promise.reject(failure(300001, 'Модель gone не найдена'));
        }
        this.current = {
          ...this.state(cwd, `new-${String(this.nextId++)}`, null, this.mode(cwd)),
          memoryEnabled: memory ?? true,
          knowledgeEnabled: knowledge ?? true,
          agentAutostart: agentAutostart ?? false,
        };
        return Promise.resolve(this.current);
      },
      resume: ({ cwd, reference }: { cwd: string; reference?: string }) => {
        this.calls.push(`resume ${reference ?? ''}`);
        const found = (this.stored.get(cwd) ?? []).find((s) => s.sessionId === reference);
        if (found === undefined) {
          // eslint-disable-next-line @typescript-eslint/prefer-promise-reject-errors -- preload rejects with plain HarnessFailure objects
          return Promise.reject(failure(300003, 'Сессия не найдена'));
        }
        this.current = this.state(cwd, found.sessionId, found.title, this.mode(cwd));
        return Promise.resolve(this.current);
      },
      list: ({ cwd }: { cwd?: string }) =>
        Promise.resolve({ sessions: [...(this.stored.get(cwd ?? '') ?? [])] }),
      delete: ({ sessionId }: { sessionId: string }) => {
        this.calls.push(`delete ${sessionId}`);
        if (this.current?.sessionId === sessionId) {
          // eslint-disable-next-line @typescript-eslint/prefer-promise-reject-errors -- preload rejects with plain HarnessFailure objects
          return Promise.reject(failure(300006, 'Текущую сессию удалить нельзя'));
        }
        for (const [cwd, list] of this.stored) {
          this.stored.set(
            cwd,
            list.filter((s) => s.sessionId !== sessionId),
          );
        }
        return Promise.resolve({ sessionId });
      },
      purge: ({ cwd }: { cwd: string }) => {
        const list = this.stored.get(cwd) ?? [];
        const kept = list.filter((s) => s.sessionId === this.current?.sessionId);
        this.stored.set(cwd, kept);
        return Promise.resolve({ deletedCount: list.length - kept.length });
      },
    },
    provider: {
      list: () => Promise.resolve({ providers: this.providers }),
      switch: ({ provider }: { provider: Provider }) => {
        this.calls.push(`provider ${provider}`);
        const cwd = this.current?.cwd ?? '/';
        this.current = {
          ...this.state(cwd, `new-${String(this.nextId++)}`, null, this.mode(cwd)),
          provider,
          model: 'claude',
        };
        return Promise.resolve(this.current);
      },
    },
    model: {
      switch: ({ model }: { model: string }) => {
        this.calls.push(`model ${model}`);
        if (model === 'missing') {
          // eslint-disable-next-line @typescript-eslint/prefer-promise-reject-errors -- preload rejects with plain HarnessFailure objects
          return Promise.reject(failure(300001, 'Модель missing не найдена'));
        }
        this.current = { ...this.requireCurrent(), model };
        return Promise.resolve(this.current);
      },
    },
    mode: {
      set: ({ mode }: { mode: Mode }) => {
        this.calls.push(`mode ${mode}`);
        this.current = { ...this.requireCurrent(), mode };
        return Promise.resolve(this.current);
      },
    },
    memory: {
      toggle: ({ enabled }: { enabled: boolean }) => {
        this.calls.push(`memory ${String(enabled)}`);
        this.current = { ...this.requireCurrent(), memoryEnabled: enabled };
        return Promise.resolve({ enabled });
      },
    },
    knowledge: {
      toggle: ({ enabled }: { enabled: boolean }) => {
        this.current = { ...this.requireCurrent(), knowledgeEnabled: enabled };
        return Promise.resolve({ enabled });
      },
    },
    agent: {
      parallel: ({ maxParallel }: { maxParallel: number }) => {
        this.parallel.push(maxParallel);
        return Promise.resolve({ maxParallel });
      },
      autostart: ({ enabled }: { enabled: boolean }) => {
        this.current = { ...this.requireCurrent(), agentAutostart: enabled };
        return Promise.resolve({ enabled });
      },
    },
    thinking: {
      toggle: ({ enabled }: { enabled: boolean }) => {
        this.calls.push(`thinking ${String(enabled)}`);
        this.current = { ...this.requireCurrent(), thinkingEnabled: enabled };
        return Promise.resolve({ enabled });
      },
    },
    context: {
      usage: () => {
        this.usageCalls++;
        return Promise.resolve({ usedTokens: 1200, budgetTokens: 32000, percent: 3.75 });
      },
    },
    prefs: {
      load: () => Promise.resolve(defaultPrefs()),
      save: (prefs: Prefs) => {
        this.savedPrefs.push(prefs);
        return Promise.resolve();
      },
    },
    chatsDirectory: () =>
      this.chats === null ? Promise.reject(new Error('no chats')) : Promise.resolve(this.chats),
    dialog: { pickDirectory: () => Promise.resolve(this.pickedDirectory) },
  };
}

function failure(code: number, message: string): HarnessFailure {
  return { code, message, harnessCode: String(code) };
}

const INFO: InitializeResult = {
  protocolVersion: '3',
  harnessVersion: 'test',
  providers: [],
  state: {
    sessionId: null,
    title: null,
    cwd: '/',
    provider: 'ollama',
    model: 'q',
    mode: 'chat',
    thinkingEnabled: false,
    thinkingSupported: false,
    toolsSupported: true,
    memoryEnabled: true,
    knowledgeEnabled: true,
    agentAutostart: false,
  },
};

describe('workspace store', () => {
  let harness: FakeHarness;
  let store: WorkspaceStore;

  beforeEach(async () => {
    harness = new FakeHarness();
    store = createWorkspaceStore(harness.api as unknown as HarnessApi);
    await store.getState().loadPrefs();
  });

  async function connectWithProject(path: string): Promise<void> {
    harness.pickedDirectory = path;
    await store.getState().onConnected(INFO);
    await store.getState().addProject();
  }

  const starts = () => harness.calls.filter((call) => call.startsWith('start'));

  describe('chats', () => {
    it('lists the chats but starts no session when the app connects: the welcome shows', async () => {
      // Arrange
      harness.store(CHATS, 'c1', 'Вчерашний чат');

      // Act
      await store.getState().onConnected(INFO);

      // Assert
      const state = store.getState();
      expect(state.chatsDirectory).toBe(CHATS);
      expect(state.prefs.activeProject).toBeNull();
      expect(state.session).toBeNull();
      expect(state.sessionsByCwd[CHATS]?.map((s) => s.sessionId)).toEqual(['c1']);
      expect(contextSessions(state).map((s) => s.sessionId)).toEqual(['c1']);
      expect(starts()).toEqual([]);
    });

    it('a new chat leaves the project for the chats, in chat mode', async () => {
      // Arrange
      await connectWithProject('/work/app');

      // Act
      await store.getState().newChat();

      // Assert
      const state = store.getState();
      expect(state.prefs.activeProject).toBeNull();
      expect(isChatContext(state)).toBe(true);
      expect(contextCwd(state)).toBe(CHATS);
      expect(state.session).toMatchObject({ cwd: CHATS, mode: 'chat' });
      expect(harness.savedPrefs.at(-1)?.activeProject).toBeNull();
    });

    it('resumes a chat in chat mode', async () => {
      // Arrange
      harness.store(CHATS, 'c1', 'Чат');
      await connectWithProject('/work/app');

      // Act
      await store.getState().resumeSession('c1', CHATS);

      // Assert
      expect(harness.calls.at(-1)).toBe('resume c1');
      expect(store.getState().session).toMatchObject({ sessionId: 'c1', mode: 'chat' });
      expect(store.getState().prefs.activeProject).toBeNull();
    });

    it('reports the missing chats folder instead of starting a session', async () => {
      // Arrange
      harness.chats = null;
      await store.getState().loadPrefs();

      // Act
      await store.getState().onConnected(INFO);

      // Assert
      expect(store.getState().chatsDirectory).toBeNull();
      expect(store.getState().error).toContain('Папка чатов недоступна');
      expect(harness.calls).toEqual([]);
    });

    it('keeps a chat in chat mode and refuses the agent modes there', async () => {
      // Arrange
      await store.getState().onConnected(INFO);
      await store.getState().newChat();
      const calls = [...harness.calls];

      // Act
      await store.getState().setMode('auto');

      // Assert
      expect(isChatSession(store.getState())).toBe(true);
      expect(store.getState().session?.mode).toBe('chat');
      expect(harness.calls).toEqual(calls);
    });

    it('a session of a project is not a chat', async () => {
      // Arrange
      await connectWithProject('/work/app');

      // Act
      const chat = isChatSession(store.getState());

      // Assert
      expect(chat).toBe(false);
    });

    it('picks a project for a workflow run without leaving the chat', async () => {
      // Arrange
      await store.getState().onConnected(INFO);
      harness.pickedDirectory = '/work/new';

      // Act
      const picked = await store.getState().pickProject();

      // Assert
      expect(picked).toBe('/work/new');
      expect(store.getState().prefs.projects.map((project) => project.path)).toEqual(['/work/new']);
      expect(store.getState().prefs.activeProject).toBeNull();
      expect(starts()).toEqual([]);
    });

    it('/clear in a chat starts another chat, in a project another project session', async () => {
      // Arrange
      await store.getState().onConnected(INFO);

      // Act
      await store.getState().newSession();
      harness.pickedDirectory = '/work/app';
      await store.getState().addProject();
      await store.getState().newSession();

      // Assert
      expect(starts()).toEqual([`start ${CHATS}`, 'start /work/app', 'start /work/app']);
    });

    it('asks to purge old chats in the chat context', async () => {
      // Arrange
      harness.store(CHATS, 'c1', 'Старый');
      await store.getState().onConnected(INFO);

      // Act
      store.getState().requestPurge();
      const confirm = store.getState().confirm;
      await store.getState().resolveConfirm(true);

      // Assert
      expect(confirm?.title).toBe('Удалить старые чаты?');
      expect(store.getState().sessionsByCwd[CHATS]).toEqual([]);
    });
  });

  describe('projects', () => {
    it('adds a picked folder, expands it and starts a session there that asks before changes', async () => {
      // Arrange
      harness.store('/work/app', 's1', 'Первая');
      harness.pickedDirectory = '/work/app';
      await store.getState().onConnected(INFO);

      // Act
      await store.getState().addProject();

      // Assert
      const state = store.getState();
      expect(state.prefs.projects).toEqual([{ path: '/work/app', name: 'app' }]);
      expect(state.prefs.activeProject).toBe('/work/app');
      expect(state.prefs.expandedProjects).toEqual(['/work/app']);
      expect(state.session).toMatchObject({ cwd: '/work/app', mode: 'manual' });
      expect(state.sessionsByCwd['/work/app']?.map((s) => s.sessionId)).toEqual(['s1']);
      expect(state.providers).toHaveLength(1);
      expect(harness.savedPrefs.at(-1)?.activeProject).toBe('/work/app');
    });

    it('does nothing when the folder dialog is cancelled', async () => {
      // Arrange
      await store.getState().onConnected(INFO);
      const calls = [...harness.calls];
      harness.pickedDirectory = null;

      // Act
      await store.getState().addProject();

      // Assert
      expect(store.getState().prefs.projects).toEqual([]);
      expect(harness.calls).toEqual(calls);
    });

    it('starts a project session in chat mode when the model cannot call tools', async () => {
      // Arrange
      await store.getState().onConnected(INFO);
      harness.tools = false;

      // Act
      harness.pickedDirectory = '/work/app';
      await store.getState().addProject();

      // Assert
      expect(store.getState().error).toBeNull();
      expect(store.getState().session).toMatchObject({ cwd: '/work/app', mode: 'chat' });
    });

    it('expands a project with its sessions and collapses it without starting one', async () => {
      // Arrange
      harness.store('/work/lib', 'l1', 'Lib');
      await connectWithProject('/work/app');
      harness.pickedDirectory = '/work/lib';
      await store.getState().addProject();
      await store.getState().newChat();
      await store.getState().toggleProject('/work/lib');
      const callsBefore = harness.calls.length;

      // Act
      await store.getState().toggleProject('/work/lib');
      const expanded = store.getState().prefs.expandedProjects;
      await store.getState().refreshSessions();

      // Assert
      expect(callsBefore).toBe(harness.calls.length);
      expect(expanded).toEqual(['/work/app', '/work/lib']);
      expect(store.getState().sessionsByCwd['/work/lib']?.map((s) => s.sessionId)).toEqual(['l1']);
      expect(store.getState().session?.cwd).toBe(CHATS);
    });

    it('resumes a session of another project and makes it the context', async () => {
      // Arrange
      harness.store('/work/lib', 'l1', 'Lib');
      await connectWithProject('/work/lib');
      await connectWithProject('/work/app');

      // Act
      await store.getState().resumeSession('l1', '/work/lib');
      await store.getState().resumeSession('l1', '/work/lib');

      // Assert
      expect(store.getState().session?.sessionId).toBe('l1');
      expect(store.getState().prefs.activeProject).toBe('/work/lib');
      expect(harness.calls.filter((call) => call === 'resume l1')).toHaveLength(1);
    });

    it('removing the active project opens a new chat and forgets its pins', async () => {
      // Arrange
      harness.store('/work/app', 's1', 'Первая');
      await connectWithProject('/work/app');
      store.getState().togglePin('s1', '/work/app');

      // Act
      await store.getState().removeProject('/work/app');

      // Assert
      const state = store.getState();
      expect(state.prefs.projects).toEqual([]);
      expect(state.prefs.activeProject).toBeNull();
      expect(state.prefs.expandedProjects).toEqual([]);
      expect(state.prefs.pinned).toEqual([]);
      expect(state.sessionsByCwd['/work/app']).toBeUndefined();
      expect(state.session).toMatchObject({ cwd: CHATS, mode: 'chat' });
    });

    it('removing another project keeps the current session', async () => {
      // Arrange
      await connectWithProject('/work/lib');
      await connectWithProject('/work/app');
      const sessionId = store.getState().session?.sessionId;

      // Act
      await store.getState().removeProject('/work/lib');

      // Assert
      expect(store.getState().prefs.projects.map((p) => p.path)).toEqual(['/work/app']);
      expect(store.getState().session?.sessionId).toBe(sessionId);
    });
  });

  it('pins, renames locally and unpins, saving each change', async () => {
    // Arrange
    harness.store('/work/app', 's1', 'Первая');
    await connectWithProject('/work/app');

    // Act
    store.getState().togglePin('s1', '/work/app');
    store.getState().renameSession('s1', '  Важная ');
    const pinned = store.getState().prefs;
    store.getState().togglePin('s1', '/work/app');
    store.getState().renameSession('s1', ' ');

    // Assert
    expect(pinned.pinned).toEqual([{ sessionId: 's1', cwd: '/work/app' }]);
    expect(pinned.titles).toEqual({ s1: 'Важная' });
    expect(store.getState().prefs.pinned).toEqual([]);
    expect(store.getState().prefs.titles).toEqual({});
    expect(harness.savedPrefs.at(-1)).toEqual(store.getState().prefs);
  });

  it('deletes another session after confirmation and drops its pin and title', async () => {
    // Arrange
    harness.store('/work/app', 's1', 'Первая');
    await connectWithProject('/work/app');
    store.getState().togglePin('s1', '/work/app');
    store.getState().renameSession('s1', 'Важная');

    // Act
    store.getState().requestDelete('s1', '/work/app');
    const confirm = store.getState().confirm;
    await store.getState().resolveConfirm(true);

    // Assert
    expect(confirm?.message).toContain('«Важная»');
    expect(store.getState().sessionsByCwd['/work/app']).toEqual([]);
    expect(store.getState().prefs.pinned).toEqual([]);
    expect(store.getState().prefs.titles).toEqual({});
  });

  it('moves to a new session of the same context before deleting the one in use', async () => {
    // Arrange
    harness.store('/work/app', 's1', 'Первая');
    await connectWithProject('/work/app');
    await store.getState().resumeSession('s1', '/work/app');

    // Act
    await store.getState().deleteSession('s1', '/work/app');

    // Assert
    expect(store.getState().error).toBeNull();
    expect(store.getState().session?.sessionId).not.toBe('s1');
    expect(harness.calls.slice(-2)).toEqual(['start /work/app', 'delete s1']);
  });

  it('keeps the session when deletion is cancelled', async () => {
    // Arrange
    harness.store('/work/app', 's1', 'Первая');
    await connectWithProject('/work/app');
    store.getState().requestDelete('s1', '/work/app');

    // Act
    await store.getState().resolveConfirm(false);

    // Assert
    expect(store.getState().confirm).toBeNull();
    expect(store.getState().sessionsByCwd['/work/app']).toHaveLength(1);
  });

  it('shows the harness error message when an action fails', async () => {
    // Arrange
    await connectWithProject('/work/app');

    // Act
    await store.getState().resumeSession('missing', '/work/app');

    // Assert
    expect(store.getState().error).toBe('Сессия не найдена');
    expect(store.getState().busy).toBe(false);
  });

  it('after a restart, resumes the stored session that was open', async () => {
    // Arrange
    harness.store('/work/app', 's1', 'Первая');
    await connectWithProject('/work/app');
    await store.getState().resumeSession('s1', '/work/app');
    store.getState().onDisconnected();

    // Act
    await store.getState().onConnected(INFO);

    // Assert
    expect(store.getState().session?.sessionId).toBe('s1');
    expect(harness.calls.at(-1)).toBe('resume s1');
  });

  it('after a restart, starts a new session when the open one was never stored', async () => {
    // Arrange
    await connectWithProject('/work/app');
    store.getState().onDisconnected();

    // Act
    await store.getState().onConnected(INFO);

    // Assert
    expect(store.getState().error).toBeNull();
    expect(harness.calls.slice(-2)).toEqual(['resume new-1', 'start /work/app']);
  });

  it('clamps widths and saves layout only when asked to persist', () => {
    // Arrange
    const saves = harness.savedPrefs.length;

    // Act
    store.getState().setLayout({ leftWidth: 5000 }, false);
    const whileDragging = harness.savedPrefs.length;
    const clamped = store.getState().prefs.layout.leftWidth;
    store.getState().setLayout({ leftWidth: 300 }, true);

    // Assert
    expect(whileDragging).toBe(saves);
    expect(clamped).toBe(420);
    expect(harness.savedPrefs.at(-1)?.layout.leftWidth).toBe(300);
  });

  it('opening a session loads its context usage', async () => {
    // Arrange
    await store.getState().onConnected(INFO);

    // Act
    await store.getState().newChat();

    // Assert
    expect(store.getState().contextUsage).toEqual({
      usedTokens: 1200,
      budgetTokens: 32000,
      percent: 3.75,
    });
  });

  it('switches the provider only after confirmation, in a new session', async () => {
    // Arrange
    await connectWithProject('/work/app');
    const before = store.getState().session?.sessionId;

    // Act
    store.getState().requestProviderSwitch('anthropic');
    const pending = store.getState().confirm;
    const callsBeforeConfirm = [...harness.calls];
    await store.getState().resolveConfirm(true);

    // Assert
    expect(pending?.title).toContain('anthropic');
    expect(callsBeforeConfirm).not.toContain('provider anthropic');
    expect(harness.calls.at(-1)).toBe('provider anthropic');
    expect(store.getState().session?.provider).toBe('anthropic');
    expect(store.getState().session?.sessionId).not.toBe(before);
  });

  it('switches to the chosen model of another provider', async () => {
    // Arrange
    await connectWithProject('/work/app');

    // Act
    store.getState().requestProviderSwitch('anthropic', 'claude-other');
    await store.getState().resolveConfirm(true);

    // Assert
    expect(harness.calls.slice(-2)).toEqual(['provider anthropic', 'model claude-other']);
    expect(store.getState().session?.model).toBe('claude-other');
  });

  it('does not ask to switch to the provider already in use', async () => {
    // Arrange
    await connectWithProject('/work/app');

    // Act
    store.getState().requestProviderSwitch('ollama');

    // Assert
    expect(store.getState().confirm).toBeNull();
  });

  it('changes model, mode and thinking in the same session', async () => {
    // Arrange
    await connectWithProject('/work/app');
    const sessionId = store.getState().session?.sessionId;
    const usageBefore = harness.usageCalls;

    // Act
    await store.getState().setMode('accept-edits');
    await store.getState().setThinking(true);
    await store.getState().switchModel('llama3');

    // Assert
    const session = store.getState().session;
    expect(session?.sessionId).toBe(sessionId);
    expect(session?.mode).toBe('accept-edits');
    expect(session?.thinkingEnabled).toBe(true);
    expect(session?.model).toBe('llama3');
    expect(harness.calls.slice(-3)).toEqual(['mode accept-edits', 'thinking true', 'model llama3']);
    expect(harness.usageCalls - usageBefore).toBe(3);
  });

  it('starts sessions with the global knowledge switch and toggles the open one alone', async () => {
    // Arrange
    await connectWithProject('/work/app');

    // Act
    await store.getState().setKnowledge(false);
    const toggled = store.getState().session?.knowledgeEnabled;
    const kept = store.getState().prefs.knowledgeEnabled;
    await store.getState().setKnowledgeDefault(false);
    await store.getState().newChat();

    // Assert
    expect([toggled, kept]).toEqual([false, true]);
    expect(harness.knowledgeFlags).toEqual([true, false]);
    expect(harness.savedPrefs.at(-1)?.knowledgeEnabled).toBe(false);
  });

  it('starts sessions with the agent autostart of the settings and toggles the open one alone', async () => {
    // Arrange
    await connectWithProject('/work/app');

    // Act
    const initial = store.getState().session?.agentAutostart;
    await store.getState().setAgentAutostart(true);
    const toggled = store.getState().session?.agentAutostart;
    const kept = store.getState().prefs.settings.agentAutostart;
    await store.getState().updateSettings({ agentAutostart: true });
    await store.getState().newChat();

    // Assert
    expect([initial, toggled, kept]).toEqual([false, true, false]);
    expect(store.getState().session?.agentAutostart).toBe(true);
  });

  it('starts sessions with the global memory switch and toggles the open one alone', async () => {
    // Arrange
    await connectWithProject('/work/app');
    const sessionId = store.getState().session?.sessionId;

    // Act
    await store.getState().setMemory(false);
    const toggled = store.getState().session;
    await store.getState().setMemoryDefault(false);
    await store.getState().newChat();

    // Assert
    expect(toggled).toMatchObject({ sessionId, memoryEnabled: false });
    expect(harness.memoryFlags).toEqual([true, false]);
    expect(store.getState().session?.memoryEnabled).toBe(false);
    expect(store.getState().prefs.memoryEnabled).toBe(false);
    expect(harness.savedPrefs.at(-1)?.memoryEnabled).toBe(false);
  });

  it('keeps the session and shows the error when a model switch fails', async () => {
    // Arrange
    await connectWithProject('/work/app');

    // Act
    await store.getState().switchModel('missing');

    // Assert
    expect(store.getState().session?.model).toBe('qwen3.5:27b');
    expect(store.getState().error).toBe('Модель missing не найдена');
  });

  describe('settings', () => {
    const PROVIDERS: InitializeResult['providers'] = [
      {
        provider: 'ollama',
        kind: 'ollama',
        displayName: 'Ollama',
        available: true,
        active: true,
        defaultModel: 'q',
      },
      {
        provider: 'anthropic',
        kind: 'anthropic',
        displayName: 'Claude API',
        available: true,
        active: false,
        defaultModel: 'claude',
      },
    ];

    it('starts every new session with the provider and the model of the settings', async () => {
      // Arrange
      await store
        .getState()
        .updateSettings({ startupProvider: 'anthropic', defaultModel: 'claude-sonnet' });

      harness.providers = PROVIDERS;

      // Act
      await store.getState().onConnected({ ...INFO, providers: PROVIDERS });
      await store.getState().newChat();
      await store.getState().newChat();

      // Assert
      expect(starts()).toEqual([
        `start ${CHATS} anthropic claude-sonnet`,
        `start ${CHATS} anthropic claude-sonnet`,
      ]);
    });

    it('starts with the default model of the provider when the chosen model is gone', async () => {
      // Arrange
      await store.getState().updateSettings({ startupProvider: 'anthropic', defaultModel: 'gone' });
      await store.getState().onConnected({ ...INFO, providers: PROVIDERS });

      // Act
      await store.getState().newChat();

      // Assert
      expect(starts()).toEqual([`start ${CHATS} anthropic gone`, `start ${CHATS} anthropic`]);
      expect(store.getState().session).not.toBeNull();
      expect(store.getState().error).toBeNull();
    });

    it('ignores a startup provider that is unavailable', async () => {
      // Arrange
      await store.getState().updateSettings({ startupProvider: 'anthropic' });
      const providers = PROVIDERS.map((item) => ({ ...item, available: item.active }));

      // Act
      await store.getState().onConnected({ ...INFO, providers });
      await store.getState().newChat();

      // Assert
      expect(starts()).toEqual([`start ${CHATS}`]);
    });

    it('sends the limit of agents on every connection and on a change', async () => {
      // Act
      await store.getState().updateSettings({ agentParallel: 2 });
      await store.getState().onConnected(INFO);
      await store.getState().updateSettings({ agentParallel: 8 });
      await store.getState().updateSettings({ showThinking: false });
      store.getState().onDisconnected();
      await store.getState().onConnected(INFO);

      // Assert
      expect(harness.parallel).toEqual([2, 8, 8]);
    });

    it('saves a settings change', async () => {
      // Arrange
      const binary = '/opt/harness/bin/harness';

      // Act
      await store.getState().updateSettings({ harnessBinary: binary, showThinking: false });

      // Assert
      expect(harness.savedPrefs.at(-1)?.settings).toMatchObject({
        harnessBinary: binary,
        showThinking: false,
      });
    });

    it('toggles the right panel and remembers it', () => {
      // Arrange
      const visible = store.getState().prefs.layout.rightVisible;

      // Act
      store.getState().toggleRightPanel();

      // Assert
      expect(store.getState().prefs.layout.rightVisible).toBe(!visible);
      expect(harness.savedPrefs.at(-1)?.layout.rightVisible).toBe(!visible);
    });

    it('opens the panel of a narrow window over the chat and forgets it', () => {
      // Arrange
      const visible = store.getState().prefs.layout.rightVisible;
      store.getState().setNarrow(true);
      const closed = rightPanelShown(store.getState());

      // Act
      store.getState().toggleRightPanel();
      const opened = rightPanelShown(store.getState());
      store.getState().setNarrow(false);

      // Assert
      expect([closed, opened]).toEqual([false, true]);
      expect(rightPanelShown(store.getState())).toBe(visible);
      expect(store.getState().prefs.layout.rightVisible).toBe(visible);
    });
  });
});
