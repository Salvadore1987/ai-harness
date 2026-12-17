import { beforeEach, describe, expect, it } from 'vitest';
import type { HarnessApi, HarnessFailure } from '@shared/api';
import { defaultPrefs, type Prefs } from '@shared/prefs';
import type {
  InitializeResult,
  Mode,
  Provider,
  SessionState,
  SessionSummary,
} from '@shared/protocol';
import { createWorkspaceStore, type WorkspaceStore } from './workspace';

/** In-memory harness: sessions per directory, the current one, saved prefs. */
class FakeHarness {
  readonly stored = new Map<string, SessionSummary[]>();
  current: SessionState | null = null;
  savedPrefs: Prefs[] = [];
  pickedDirectory: string | null = null;
  calls: string[] = [];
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

  private state(cwd: string, sessionId: string, title: string | null): SessionState {
    return {
      sessionId,
      title,
      cwd,
      provider: 'ollama',
      model: 'qwen3.5:27b',
      mode: 'chat',
      thinkingEnabled: false,
      thinkingSupported: true,
      toolsSupported: true,
    };
  }

  readonly api = {
    session: {
      start: ({ cwd, provider }: { cwd: string; provider?: Provider }) => {
        this.calls.push(provider === undefined ? `start ${cwd}` : `start ${cwd} ${provider}`);
        this.current = this.state(cwd, `new-${String(this.nextId++)}`, null);
        return Promise.resolve(this.current);
      },
      resume: ({ cwd, reference }: { cwd: string; reference?: string }) => {
        this.calls.push(`resume ${reference ?? ''}`);
        const found = (this.stored.get(cwd) ?? []).find((s) => s.sessionId === reference);
        if (found === undefined) {
          // eslint-disable-next-line @typescript-eslint/prefer-promise-reject-errors -- preload rejects with plain HarnessFailure objects
          return Promise.reject(failure(300003, 'Сессия не найдена'));
        }
        this.current = this.state(cwd, found.sessionId, found.title);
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
      list: () =>
        Promise.resolve({
          providers: [
            { provider: 'ollama' as const, available: true, active: true, defaultModel: 'q' },
          ],
        }),
      switch: ({ provider }: { provider: Provider }) => {
        this.calls.push(`provider ${provider}`);
        const cwd = this.current?.cwd ?? '/';
        this.current = {
          ...this.state(cwd, `new-${String(this.nextId++)}`, null),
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
    dialog: { pickDirectory: () => Promise.resolve(this.pickedDirectory) },
  };
}

function failure(code: number, message: string): HarnessFailure {
  return { code, message, harnessCode: String(code) };
}

const INFO: InitializeResult = {
  protocolVersion: '1',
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

  it('adds a picked folder as the active project and starts a session there', async () => {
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
    expect(state.session?.cwd).toBe('/work/app');
    expect(state.sessions.map((s) => s.sessionId)).toEqual(['s1']);
    expect(state.providers).toHaveLength(1);
    expect(harness.savedPrefs.at(-1)?.activeProject).toBe('/work/app');
  });

  it('does nothing when the folder dialog is cancelled', async () => {
    // Arrange
    await store.getState().onConnected(INFO);
    harness.pickedDirectory = null;

    // Act
    await store.getState().addProject();

    // Assert
    expect(store.getState().prefs.projects).toEqual([]);
    expect(harness.calls).toEqual([]);
  });

  it('switching projects starts a session in the new one and lists its sessions', async () => {
    // Arrange
    harness.store('/work/lib', 'l1', 'Lib');
    await connectWithProject('/work/app');
    harness.pickedDirectory = '/work/lib';
    await store.getState().addProject();

    // Act
    await store.getState().selectProject('/work/app');

    // Assert
    expect(store.getState().session?.cwd).toBe('/work/app');
    expect(store.getState().sessions).toEqual([]);
    expect(harness.calls.filter((call) => call.startsWith('start'))).toHaveLength(3);
  });

  it('resumes a session from the list and skips the one already open', async () => {
    // Arrange
    harness.store('/work/app', 's1', 'Первая');
    await connectWithProject('/work/app');

    // Act
    await store.getState().resumeSession('s1');
    await store.getState().resumeSession('s1');

    // Assert
    expect(store.getState().session?.sessionId).toBe('s1');
    expect(harness.calls.filter((call) => call === 'resume s1')).toHaveLength(1);
  });

  it('pins, renames locally and unpins, saving each change', async () => {
    // Arrange
    harness.store('/work/app', 's1', 'Первая');
    await connectWithProject('/work/app');

    // Act
    store.getState().togglePin('s1');
    store.getState().renameSession('s1', '  Важная ');
    const pinned = store.getState().prefs;
    store.getState().togglePin('s1');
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
    store.getState().togglePin('s1');
    store.getState().renameSession('s1', 'Важная');

    // Act
    store.getState().requestDelete('s1');
    const confirm = store.getState().confirm;
    await store.getState().resolveConfirm(true);

    // Assert
    expect(confirm?.message).toContain('«Важная»');
    expect(store.getState().sessions).toEqual([]);
    expect(store.getState().prefs.pinned).toEqual([]);
    expect(store.getState().prefs.titles).toEqual({});
  });

  it('moves to a new session before deleting the one in use', async () => {
    // Arrange
    harness.store('/work/app', 's1', 'Первая');
    await connectWithProject('/work/app');
    await store.getState().resumeSession('s1');

    // Act
    await store.getState().deleteSession('s1');

    // Assert
    expect(store.getState().error).toBeNull();
    expect(store.getState().session?.sessionId).not.toBe('s1');
    expect(harness.calls.slice(-2)).toEqual(['start /work/app', 'delete s1']);
  });

  it('keeps the session when deletion is cancelled', async () => {
    // Arrange
    harness.store('/work/app', 's1', 'Первая');
    await connectWithProject('/work/app');
    store.getState().requestDelete('s1');

    // Act
    await store.getState().resolveConfirm(false);

    // Assert
    expect(store.getState().confirm).toBeNull();
    expect(store.getState().sessions).toHaveLength(1);
  });

  it('shows the harness error message when an action fails', async () => {
    // Arrange
    await connectWithProject('/work/app');

    // Act
    await store.getState().resumeSession('missing');

    // Assert
    expect(store.getState().error).toBe('Сессия не найдена');
    expect(store.getState().busy).toBe(false);
  });

  it('after a restart, resumes the stored session that was open', async () => {
    // Arrange
    harness.store('/work/app', 's1', 'Первая');
    await connectWithProject('/work/app');
    await store.getState().resumeSession('s1');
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

  it('removing the active project opens the next one and forgets its pins', async () => {
    // Arrange
    harness.store('/work/app', 's1', 'Первая');
    await connectWithProject('/work/app');
    store.getState().togglePin('s1');
    harness.pickedDirectory = '/work/lib';
    await store.getState().addProject();
    await store.getState().selectProject('/work/app');

    // Act
    await store.getState().removeProject('/work/app');

    // Assert
    expect(store.getState().prefs.projects.map((p) => p.path)).toEqual(['/work/lib']);
    expect(store.getState().prefs.activeProject).toBe('/work/lib');
    expect(store.getState().prefs.pinned).toEqual([]);
    expect(store.getState().session?.cwd).toBe('/work/lib');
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
    harness.pickedDirectory = '/work/app';
    await store.getState().onConnected(INFO);

    // Act
    await store.getState().addProject();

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
    await store.getState().setMode('agent');
    await store.getState().setThinking(true);
    await store.getState().switchModel('llama3');

    // Assert
    const session = store.getState().session;
    expect(session?.sessionId).toBe(sessionId);
    expect(session?.mode).toBe('agent');
    expect(session?.thinkingEnabled).toBe(true);
    expect(session?.model).toBe('llama3');
    expect(harness.calls.slice(-3)).toEqual(['mode agent', 'thinking true', 'model llama3']);
    expect(harness.usageCalls - usageBefore).toBe(3);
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
      { provider: 'ollama', available: true, active: true, defaultModel: 'q' },
      { provider: 'anthropic', available: true, active: false, defaultModel: 'claude' },
    ];

    it('starts the first session with the provider of the settings', async () => {
      // Arrange
      harness.pickedDirectory = '/work/app';
      await store.getState().updateSettings({ startupProvider: 'anthropic' });

      // Act
      await store.getState().onConnected({ ...INFO, providers: PROVIDERS });
      await store.getState().addProject();
      await store.getState().newSession();

      // Assert
      expect(harness.calls.filter((call) => call.startsWith('start'))).toEqual([
        'start /work/app anthropic',
        'start /work/app',
      ]);
    });

    it('ignores a startup provider that is unavailable', async () => {
      // Arrange
      harness.pickedDirectory = '/work/app';
      await store.getState().updateSettings({ startupProvider: 'anthropic' });
      const providers = PROVIDERS.map((item) => ({ ...item, available: item.active }));

      // Act
      await store.getState().onConnected({ ...INFO, providers });
      await store.getState().addProject();

      // Assert
      expect(harness.calls).toContain('start /work/app');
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
  });
});
