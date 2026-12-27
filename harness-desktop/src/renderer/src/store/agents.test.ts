import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createStore } from 'zustand/vanilla';
import type { HarnessApi, HarnessFailure } from '@shared/api';
import { RpcErrorCode, type Agent, type AgentProblem } from '@shared/protocol';
import { emptyAgent, updateAgent } from '../lib/agents';
import { createAgentsStore, unsavedAgent, type AgentsStore } from './agents';
import type { WorkflowsStore } from './workflows';
import type { ConfirmRequest, WorkspaceStore } from './workspace';

const REVIEWER: Agent = {
  name: 'reviewer',
  scope: 'project',
  revision: 'r1',
  definition: { ...emptyAgent('reviewer'), description: 'Ревью', provider: 'ollama', model: 'q' },
  workflows: ['feature'],
  problems: [],
};
const IN_PROJECT: { activeProject: string | null; projects: [] } = {
  activeProject: '/work/app',
  projects: [],
};
const BLANK: AgentProblem = { kind: 'field_required', detail: 'model', message: 'нет модели' };

function failure(code: number): HarnessFailure {
  return { code, message: `отказ ${String(code)}`, harnessCode: String(code) };
}

/** Harness double: agents by `scope:name`, a save checks the revision as the harness does. */
class Fixture {
  readonly calls: [string, unknown][] = [];
  readonly stored = new Map<string, Agent>([['project:reviewer', REVIEWER]]);
  readonly documents: unknown[] = [];
  confirm: ConfirmRequest | null = null;
  picked: string | null = '/in/coder.md';
  /** Answers of `agent.validate`, sent when the test wants. */
  readonly validations: ((problems: AgentProblem[]) => void)[] = [];

  readonly workspace = createStore(() => ({
    connected: true,
    session: { sessionId: 's1' },
    chatsDirectory: '/home/chats',
    prefs: IN_PROJECT,
    requestConfirm: (request: ConfirmRequest) => {
      this.confirm = request;
    },
  }));

  readonly workflows = createStore<{ open: boolean; hide: () => void }>()((set) => ({
    open: false,
    hide: () => set({ open: false }),
  }));

  /** Handler of `turn.toolResult`. */
  toolResult: (event: { name: string; ok: boolean }) => void = () => undefined;

  readonly api = {
    on: (_method: string, handler: (event: { name: string; ok: boolean }) => void) => {
      this.toolResult = handler;
    },
    skills: { list: () => Promise.resolve({ skills: [] }) },
    dialog: { pickAgent: () => Promise.resolve(this.picked) },
    export: {
      markdown: (request: unknown) => {
        this.documents.push(request);
        return Promise.resolve('/out/file.md');
      },
    },
    agent: {
      list: () =>
        Promise.resolve({
          agents: [...this.stored.values()].map(({ name, scope }) => ({
            name,
            scope,
            overridden: false,
            problems: 0,
          })),
        }),
      get: ({ name, scope }: { name: string; scope: string }) => {
        const agent = this.stored.get(`${scope}:${name}`);
        return agent === undefined
          ? this.refuse(RpcErrorCode.AGENT_NOT_FOUND)
          : Promise.resolve(agent);
      },
      validate: () =>
        new Promise((resolve) => {
          this.validations.push((problems) => resolve({ problems }));
        }),
      save: (params: { scope: 'project'; definition: Agent['definition']; revision: unknown }) => {
        this.calls.push(['save', params]);
        const name = params.definition?.name ?? '';
        const key = `${params.scope}:${name}`;
        if ((this.stored.get(key)?.revision ?? null) !== params.revision) {
          return this.refuse(RpcErrorCode.AGENT_CONFLICT);
        }
        const revision = `r${String(this.calls.length + 1)}`;
        this.stored.set(key, {
          ...REVIEWER,
          name,
          scope: params.scope,
          revision,
          ...(params.definition === undefined ? {} : { definition: params.definition }),
        });
        return Promise.resolve({ revision, problems: [] });
      },
      delete: ({ name, scope }: { name: string; scope: string }) => {
        this.calls.push(['delete', name]);
        return Promise.resolve({ deleted: this.stored.delete(`${scope}:${name}`) });
      },
      export: (params: unknown) => {
        this.calls.push(['export', params]);
        return Promise.resolve({ markdown: '---', path: null });
      },
      doc: () => Promise.resolve({ markdown: '# Агенты', path: null }),
      importPreview: () =>
        Promise.resolve({ definition: emptyAgent('reviewer'), problems: [BLANK], taken: [] }),
    },
  };

  /** Rejects as the preload does: a plain object, not an Error. */
  private refuse(code: number): Promise<never> {
    // eslint-disable-next-line @typescript-eslint/prefer-promise-reject-errors
    return Promise.reject(failure(code));
  }

  names(): string[] {
    return [...this.stored.keys()];
  }
}

describe('agents store', () => {
  let fixture: Fixture;
  let store: AgentsStore;

  const change = (fields: Parameters<typeof updateAgent>[1]): void => {
    const definition = store.getState().editor?.definition ?? emptyAgent('');
    store.getState().changeAgent(updateAgent(definition, fields));
  };

  beforeEach(async () => {
    vi.useFakeTimers();
    fixture = new Fixture();
    store = createAgentsStore(
      fixture.api as unknown as HarnessApi,
      fixture.workspace as unknown as WorkspaceStore,
      fixture.workflows as unknown as WorkflowsStore,
    );
    await store.getState().show();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('is never open together with Workflows and gives way to the chat', async () => {
    // Act
    fixture.workflows.setState({ open: true });
    const overWorkflows = store.getState().open;
    await store.getState().show();
    const workflowsOpen = fixture.workflows.getState().open;
    fixture.workspace.setState({ session: { sessionId: 's2' } });

    // Assert
    expect([overWorkflows, workflowsOpen, store.getState().open]).toEqual([false, false, false]);
  });

  it('reads the list for the sidebar after agent_create, a reconnection and another project', async () => {
    // Arrange
    store.getState().hide();
    const counts: number[] = [];
    const seen = async (): Promise<void> => {
      await vi.advanceTimersByTimeAsync(0);
      counts.push(store.getState().agents.length);
    };

    // Act
    fixture.stored.set('global:a', { ...REVIEWER, name: 'a', scope: 'global' });
    fixture.toolResult({ name: 'agent_create', ok: false });
    await seen();
    fixture.toolResult({ name: 'agent_create', ok: true });
    await seen();
    fixture.stored.delete('global:a');
    fixture.workspace.setState({ connected: false });
    fixture.workspace.setState({ connected: true });
    await seen();
    fixture.stored.clear();
    fixture.workspace.setState({ prefs: { activeProject: null, projects: [] } });
    await seen();

    // Assert
    expect(counts).toEqual([1, 2, 1, 0]);
    expect(store.getState().open).toBe(false);
  });

  it('asks before the sidebar replaces unsaved changes, but not to return to them', async () => {
    // Arrange
    fixture.stored.set('project:critic', { ...REVIEWER, name: 'critic' });
    await store.getState().editAgent(REVIEWER);
    change({ thinking: true });
    store.getState().hide();

    // Act
    store.getState().openAgent(REVIEWER);
    const returned = { confirm: fixture.confirm, unsaved: unsavedAgent(store.getState().editor) };
    store.getState().newAgent();
    const kept = store.getState().editor?.definition.name;
    await fixture.confirm?.onConfirm();

    // Assert
    expect(returned).toEqual({ confirm: null, unsaved: true });
    expect(store.getState().open).toBe(true);
    expect(kept).toBe('reviewer');
    expect(store.getState().editor).toMatchObject({ revision: null });
  });

  it('closes the form of an agent deleted from the sidebar', async () => {
    // Arrange
    await store.getState().editAgent(REVIEWER);

    // Act
    await store.getState().requestDelete(REVIEWER);
    await fixture.confirm?.onConfirm();

    // Assert
    expect(store.getState().editor).toBeNull();
  });

  it('creates an agent of the project under a free name, or a global one in the chats', async () => {
    // Act
    await store.getState().createAgent();
    const inProject = store.getState().editor;
    fixture.workspace.setState({ prefs: { activeProject: null, projects: [] } });
    await store.getState().createAgent();
    const inChats = store.getState().editor;

    // Assert
    expect(inProject).toMatchObject({ scope: 'project', cwd: '/work/app', revision: null });
    expect(inProject?.definition.name).toBe('agent');
    expect(inChats).toMatchObject({ scope: 'global', cwd: '/home/chats' });
  });

  it('checks the last draft and drops the answer for an older one', async () => {
    // Arrange
    await store.getState().editAgent(REVIEWER);

    // Act
    change({ model: '' });
    await vi.advanceTimersByTimeAsync(300);
    change({ model: 'other' });
    fixture.validations[0]?.([BLANK]);
    await vi.advanceTimersByTimeAsync(300);
    const afterOld = store.getState().editor?.problems;
    fixture.validations[1]?.([{ ...BLANK, message: 'новое' }]);
    await vi.advanceTimersByTimeAsync(0);

    // Assert
    expect(afterOld).toEqual([]);
    expect(store.getState().editor?.problems.map((item) => item.message)).toEqual(['новое']);
  });

  it('saves over the revision it opened and moves a renamed agent to a new file', async () => {
    // Arrange
    await store.getState().editAgent(REVIEWER);

    // Act
    change({ thinking: true });
    await store.getState().saveAgent();
    const saved = unsavedAgent(store.getState().editor);
    change({ name: 'critic' });
    await store.getState().saveAgent();

    // Assert
    expect(saved).toBe(false);
    expect(fixture.names()).toEqual(['project:critic']);
    expect(store.getState().agents.map((agent) => agent.name)).toEqual(['critic']);
    expect(unsavedAgent(store.getState().editor)).toBe(false);
  });

  it('asks before it saves over a file changed since, and can open that file instead', async () => {
    // Arrange
    await store.getState().editAgent(REVIEWER);
    change({ thinking: true });
    fixture.stored.set('project:reviewer', { ...REVIEWER, revision: 'outside' });

    // Act
    await store.getState().saveAgent();
    const kept = fixture.stored.get('project:reviewer')?.revision;
    await fixture.confirm?.alternative?.onChoose();
    const fromDisk = store.getState().editor;
    change({ thinking: true });
    fixture.stored.set('project:reviewer', { ...REVIEWER, revision: 'again' });
    await store.getState().saveAgent();
    await fixture.confirm?.onConfirm();

    // Assert
    expect(kept).toBe('outside');
    expect(fromDisk).toMatchObject({ revision: 'outside', definition: { thinking: false } });
    expect(fixture.stored.get('project:reviewer')?.definition?.thinking).toBe(true);
    expect(store.getState().error).toBeNull();
  });

  it('imports into the form and replaces a taken agent only after consent', async () => {
    // Act
    await store.getState().importAgent();
    const editor = store.getState().editor;
    await store.getState().saveAgent();
    const before = fixture.stored.get('project:reviewer');
    await fixture.confirm?.onConfirm();

    // Assert
    expect(editor).toMatchObject({ revision: null, problems: [BLANK] });
    expect(before).toEqual(REVIEWER);
    expect(fixture.confirm?.title).toBe('Агент уже есть');
    expect(fixture.stored.get('project:reviewer')?.definition?.description).toBe('');
  });

  it('does nothing when the choice of a file is cancelled', async () => {
    // Arrange
    fixture.picked = null;

    // Act
    await store.getState().importAgent();

    // Assert
    expect(store.getState()).toMatchObject({ editor: null, error: null });
  });

  it('copies an agent as an unsaved one and asks before the copy is dropped', async () => {
    // Act
    await store.getState().duplicateAgent(REVIEWER);
    const copy = store.getState().editor;
    store.getState().closeEditor();
    const kept = store.getState().editor;
    await fixture.confirm?.onConfirm();

    // Assert
    expect(copy).toMatchObject({ revision: null, definition: { name: 'reviewer-copy' } });
    expect(kept).toBe(copy);
    expect(store.getState().editor).toBeNull();
  });

  it('names the workflows of an agent before it deletes the file', async () => {
    // Act
    await store.getState().requestDelete(REVIEWER);
    const before = fixture.names();
    await fixture.confirm?.onConfirm();

    // Assert
    expect(fixture.confirm?.message).toContain('feature');
    expect(before).toEqual(['project:reviewer']);
    expect(store.getState().agents).toEqual([]);
  });

  it('exports the stored agent and the document next to the project', async () => {
    // Arrange
    await store.getState().editAgent(REVIEWER);

    // Act
    await store.getState().exportAgent(true);
    await store.getState().exportDocument();

    // Assert
    expect(fixture.calls).toEqual([
      ['export', { cwd: '/work/app', name: 'reviewer', scope: 'project', modelInherit: true }],
    ]);
    expect(fixture.documents).toEqual([
      { markdown: '---', title: 'reviewer', defaultPath: '/work/app/reviewer.md' },
      {
        markdown: '# Агенты',
        title: 'harness-agents',
        defaultPath: '/work/app/harness-agents.md',
      },
    ]);
  });
});
