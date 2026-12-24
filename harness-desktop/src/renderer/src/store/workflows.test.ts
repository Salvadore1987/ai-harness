import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createStore } from 'zustand/vanilla';
import type { HarnessApi } from '@shared/api';
import type {
  NotificationMap,
  Workflow,
  WorkflowDefinition,
  WorkflowRun,
  WorkflowRunSummary,
} from '@shared/protocol';
import { createWorkflowsStore, unsaved, type WorkflowsStore } from './workflows';
import type { ConfirmRequest, WorkspaceStore } from './workspace';

const DEFINITION: WorkflowDefinition = {
  name: 'feature',
  start: 'plan',
  nodes: {
    plan: { type: 'agent', outcomes: { done: ['approve'] } },
    approve: { type: 'decision', outcomes: { approved: ['end'], rework: ['plan'] } },
  },
};
const FEATURE: Workflow = {
  name: 'feature',
  scope: 'project',
  revision: 'r',
  problems: [],
  definition: DEFINITION,
  comments: false,
};
const SUMMARY: WorkflowRunSummary = {
  runId: 'run-1',
  workflowName: 'feature',
  input: 'Кнопка',
  status: 'waiting',
  startedAt: '2026-12-21T10:00:00Z',
};

/** Harness double: records the calls, sends notifications on demand. */
class Fixture {
  readonly calls: [string, unknown][] = [];
  readonly listeners = new Map<string, (params: unknown) => void>();
  confirm: ConfirmRequest | null = null;
  /** Sent before the answer of the next call, as Electron may deliver them in that order. */
  beforeAnswer: (() => void) | null = null;
  workflow: Workflow = FEATURE;
  revision = 'r';
  stored: WorkflowRun = {
    ...SUMMARY,
    definition: DEFINITION,
    agents: {},
    cwd: '/work/app',
    active: ['approve'],
    nodes: {
      plan: { status: 'completed', visits: 1, answer: 'План' },
      approve: { status: 'waiting', visits: 1, question: 'Утвердить?' },
    },
  };

  readonly workspace = createStore(() => ({
    connected: true,
    session: { sessionId: 's1' },
    chatsDirectory: '/home/chats',
    prefs: {
      activeProject: '/work/app',
      projects: [
        { path: '/work/app', name: 'app' },
        { path: '/work/other', name: 'other' },
      ],
    },
    requestConfirm: (request: ConfirmRequest) => {
      this.confirm = request;
    },
  }));

  private call<T>(name: string, params: unknown, result: T): Promise<T> {
    this.calls.push([name, params]);
    const before = this.beforeAnswer;
    this.beforeAnswer = null;
    before?.();
    return Promise.resolve(result);
  }

  readonly api = {
    on: (method: string, listener: (params: unknown) => void) => {
      this.listeners.set(method, listener);
      return () => undefined;
    },
    workflow: {
      list: (params: unknown) => this.call('list', params, { workflows: [] }),
      get: (params: unknown) => this.call('get', params, this.workflow),
      validate: (params: unknown) =>
        this.call('validate', params, {
          problems: [{ kind: 'no_start', message: 'нет start' }],
        }),
      save: (params: unknown) =>
        this.call('save', params, { revision: (this.revision += '+'), problems: [] }),
      delete: (params: unknown) => this.call('delete-workflow', params, { deleted: true }),
    },
    agent: {
      list: (params: unknown) =>
        this.call('agents', params, {
          agents: [
            { name: 'coder', scope: 'project', overridden: false, problems: 0 },
            { name: 'coder', scope: 'global', overridden: true, problems: 0 },
            { name: 'broken', scope: 'global', overridden: false, problems: 1, error: 'YAML' },
          ],
        }),
      get: (params: { name: string }) =>
        params.name === 'deleted'
          ? Promise.reject(new Error('Агента нет'))
          : this.call('agent', params, {
              name: params.name,
              revision: 'a1',
              definition: { name: params.name },
            }),
    },
    tools: { list: () => Promise.resolve({ tools: [] }) },
    workflowRun: {
      list: (params: unknown) => this.call('runs', params, { runs: [SUMMARY] }),
      start: (params: unknown) => this.call('start', params, { runId: 'run-1', warnings: [] }),
      get: (params: unknown) => this.call('read', params, { run: this.stored, events: [] }),
      decide: (params: unknown) => this.call('decide', params, { runId: 'run-1' }),
      cancel: (params: unknown) => this.call('cancel', params, { cancelled: true }),
      resume: (params: unknown) => this.call('resume', params, { runId: 'run-1' }),
      delete: (params: unknown) => this.call('delete', params, { deleted: true }),
    },
  };

  emit<M extends keyof NotificationMap>(method: M, params: NotificationMap[M]): void {
    this.listeners.get(method)?.(params);
  }
}

describe('workflows store', () => {
  let fixture: Fixture;
  let store: WorkflowsStore;

  beforeEach(() => {
    fixture = new Fixture();
    store = createWorkflowsStore(
      fixture.api as unknown as HarnessApi,
      fixture.workspace as unknown as WorkspaceStore,
    );
  });

  it('starts the workflow of the dialog and follows the run by its notifications', async () => {
    // Arrange
    await store.getState().show();
    await store.getState().prepareLaunch({
      name: 'feature',
      scope: 'project',
      problems: 0,
    });

    // Act
    await store.getState().launchRun('Кнопка', '/work/app');
    fixture.emit('workflow.run.event', {
      runId: 'run-1',
      nodeId: 'plan',
      visit: 1,
      kind: 'content',
      text: 'План',
    });
    fixture.emit('workflow.run.event', {
      runId: 'run-1',
      nodeId: 'plan',
      visit: 1,
      kind: 'content',
      text: 'работа вызванного агента',
      subagentId: 'a1',
      agent: 'coder',
    });
    fixture.emit('workflow.run.event', {
      runId: 'other',
      nodeId: 'plan',
      visit: 1,
      kind: 'content',
      text: 'чужое',
    });
    fixture.emit('workflow.run.changed', {
      runId: 'run-1',
      status: 'waiting',
      nodeId: 'approve',
      active: ['approve'],
      nodes: fixture.stored.nodes,
    });

    // Assert
    expect(fixture.calls.filter(([name]) => name === 'get' || name === 'start')).toEqual([
      ['get', { cwd: '/work/app', name: 'feature', scope: 'project' }],
      ['start', { cwd: '/work/app', name: 'feature', input: 'Кнопка' }],
    ]);
    expect(store.getState()).toMatchObject({
      launch: null,
      selected: 'approve',
      run: { runId: 'run-1', status: 'waiting', active: ['approve'], input: 'Кнопка' },
    });
    expect(store.getState().events.map((event) => event.text)).toEqual([
      'План',
      'работа вызванного агента',
    ]);
  });

  it('starts a global workflow in the project chosen in the dialog, not in the context folder', async () => {
    // Arrange
    await store.getState().prepareLaunch({ name: 'feature', scope: 'global', problems: 0 });

    // Act
    await store.getState().launchRun('Кнопка', '/work/other');

    // Assert
    expect(fixture.calls.find(([name]) => name === 'start')).toEqual([
      'start',
      { cwd: '/work/other', name: 'feature', input: 'Кнопка' },
    ]);
    expect(store.getState().run?.cwd).toBe('/work/other');
  });

  it('finds the working runs of the chats and of every project, and drops a finished one', async () => {
    // Act
    await store.getState().show();
    fixture.emit('workflow.run.changed', {
      runId: 'run-1',
      status: 'completed',
      active: [],
      nodes: {},
    });
    const afterFinish = store.getState().live;

    // Assert
    expect(fixture.calls.filter(([name]) => name === 'runs').map(([, params]) => params)).toEqual([
      { cwd: '/work/app' },
      { cwd: '/home/chats' },
      { cwd: '/work/app' },
      { cwd: '/work/other' },
    ]);
    expect(store.getState().runs).toEqual([SUMMARY]);
    expect(afterFinish).toEqual([]);
  });

  it('lists a working run with its folder and the name of its project', async () => {
    // Act
    await store.getState().loadLive();

    // Assert
    expect(store.getState().live.map(({ cwd, project }) => [cwd, project])).toEqual([
      ['/home/chats', 'Чаты'],
      ['/work/app', 'app'],
      ['/work/other', 'other'],
    ]);
  });

  it('opens a failed run on its failed node, not on the node shown before', async () => {
    // Arrange
    fixture.stored = {
      ...fixture.stored,
      status: 'failed',
      active: ['plan'],
      nodes: {
        plan: {
          status: 'failed',
          visits: 3,
          failure: { reason: 'visit_limit', message: 'The node may be visited 3 times' },
        },
        approve: { status: 'completed', visits: 3, outcome: 'rework' },
      },
    };
    store.getState().select('approve');

    // Act
    await store.getState().openRun('run-1');

    // Assert
    expect(store.getState().selected).toBe('plan');
  });

  it('decides with the trimmed comment and leaves it out when empty', async () => {
    // Arrange
    await store.getState().openRun('run-1');

    // Act
    await store.getState().decide('approve', 'rework', '  Короче  ');
    await store.getState().decide('approve', 'approved', ' ');

    // Assert
    expect(fixture.calls.filter(([name]) => name === 'decide').map(([, params]) => params)).toEqual(
      [
        { runId: 'run-1', nodeId: 'approve', outcome: 'rework', comment: 'Короче' },
        { runId: 'run-1', nodeId: 'approve', outcome: 'approved' },
      ],
    );
    expect(store.getState().run?.status).toBe('running');
  });

  it('keeps the states of notifications that overtake the answers of start and decide', async () => {
    // Arrange
    await store.getState().prepareLaunch({ name: 'feature', scope: 'project', problems: 0 });
    fixture.beforeAnswer = () => {
      fixture.emit('workflow.run.changed', {
        runId: 'run-1',
        status: 'waiting',
        nodeId: 'approve',
        active: ['approve'],
        nodes: fixture.stored.nodes,
      });
      fixture.emit('workflow.run.event', {
        runId: 'run-1',
        nodeId: 'plan',
        visit: 1,
        kind: 'content',
        text: 'План',
      });
    };
    await store.getState().launchRun('Кнопка', '/work/app');
    const started = store.getState().run?.status;

    // Act
    fixture.beforeAnswer = () =>
      fixture.emit('workflow.run.changed', {
        runId: 'run-1',
        status: 'completed',
        active: [],
        nodes: { ...fixture.stored.nodes, approve: { status: 'completed', visits: 1 } },
      });
    await store.getState().decide('approve', 'approved', '');

    // Assert
    expect(started).toBe('waiting');
    expect(store.getState().events).toHaveLength(1);
    expect(store.getState().run?.status).toBe('completed');
    expect(store.getState().run?.nodes.approve?.status).toBe('completed');
  });

  it('reads a waiting run back after cancelling it, since no notification comes', async () => {
    // Arrange
    await store.getState().openRun('run-1');
    fixture.stored = { ...fixture.stored, status: 'cancelled' };

    // Act
    await store.getState().cancel();

    // Assert
    expect(fixture.calls.map(([name]) => name)).toEqual(['read', 'cancel', 'read']);
    expect(store.getState().run?.status).toBe('cancelled');
  });

  it('resumes with the copy of the run while its file is unchanged', async () => {
    // Arrange
    fixture.stored = { ...fixture.stored, status: 'failed', scope: 'project', revision: 'r' };
    await store.getState().openRun('run-1');

    // Act
    await store.getState().resume();

    // Assert
    expect(fixture.confirm).toBeNull();
    expect(fixture.calls).toContainEqual(['resume', { runId: 'run-1', reload: false }]);
  });

  it('offers the new version of a file changed after the start, or the copy of the run', async () => {
    // Arrange
    fixture.stored = { ...fixture.stored, status: 'failed', scope: 'project', revision: 'old' };
    await store.getState().openRun('run-1');

    // Act
    await store.getState().resume();
    await fixture.confirm?.onConfirm();
    await fixture.confirm?.alternative?.onChoose();

    // Assert
    expect(fixture.calls).toContainEqual([
      'get',
      { cwd: '/work/app', name: 'feature', scope: 'project' },
    ]);
    expect(fixture.calls.filter(([name]) => name === 'resume')).toEqual([
      ['resume', { runId: 'run-1', reload: true }],
      ['resume', { runId: 'run-1', reload: false }],
    ]);
  });

  it('offers the new version when an agent of the run changed, whoever started the run', async () => {
    // Arrange: the run is started here, so only the harness knows the revisions
    await store.getState().prepareLaunch({ name: 'feature', scope: 'project', problems: 0 });
    await store.getState().launchRun('Кнопка', '/work/app');
    fixture.stored = {
      ...fixture.stored,
      status: 'failed',
      scope: 'project',
      revision: 'r',
      agents: { coder: 'old', reader: 'a1', deleted: 'x' },
    };

    // Act
    await store.getState().resume();
    await fixture.confirm?.onConfirm();

    // Assert
    expect(fixture.confirm?.title).toBe('Агент изменён после старта');
    expect(fixture.confirm?.message).toContain('правили: агент coder.');
    expect(fixture.calls).toContainEqual(['resume', { runId: 'run-1', reload: true }]);
  });

  it('deletes a run after confirmation and goes back to the list', async () => {
    // Arrange
    await store.getState().openRun('run-1');

    // Act
    store.getState().requestDeleteRun(SUMMARY);
    await fixture.confirm?.onConfirm();

    // Assert
    expect(fixture.calls).toContainEqual(['delete', { runId: 'run-1' }]);
    expect(store.getState().run).toBeNull();
  });

  it('gives way to the chat when a session opens', async () => {
    // Arrange
    await store.getState().show();

    // Act
    fixture.workspace.setState({ session: { sessionId: 's2' } });

    // Assert
    expect(store.getState().open).toBe(false);
  });

  it('reads the workflows of another project for the sidebar when the context changes', () => {
    // Act
    fixture.workspace.setState({
      prefs: { ...fixture.workspace.getState().prefs, activeProject: '/work/other' },
    });

    // Assert
    expect(fixture.calls).toContainEqual(['list', { cwd: '/work/other' }]);
  });

  describe('editor', () => {
    afterEach(() => {
      vi.useRealTimers();
    });

    it('creates a workflow, checks it after a pause and saves it as a new file', async () => {
      // Arrange
      vi.useFakeTimers();
      await store.getState().createWorkflow();
      const draft: WorkflowDefinition = { name: 'flow', nodes: {} };

      // Act
      store.getState().changeWorkflow({ name: 'fl', nodes: {} });
      store.getState().changeWorkflow(draft);
      await vi.runAllTimersAsync();
      const problems = store.getState().editor?.problems;
      await store.getState().saveWorkflow();

      // Assert
      expect(fixture.calls.filter(([name]) => name === 'validate')).toEqual([
        ['validate', { definition: draft, cwd: '/work/app' }],
      ]);
      expect(problems).toEqual([{ kind: 'no_start', message: 'нет start' }]);
      expect(fixture.calls.find(([name]) => name === 'save')).toEqual([
        'save',
        { cwd: '/work/app', scope: 'project', definition: draft, revision: null },
      ]);
      expect(store.getState().editor?.revision).toBe('r+');
      expect(unsaved(store.getState().editor)).toBe(false);
    });

    it('reads the agents of its folder and checks the graph with them', async () => {
      // Arrange
      vi.useFakeTimers();
      await store.getState().editWorkflow({ name: 'feature', scope: 'project', problems: 0 });

      // Act
      await store.getState().refreshAgents();
      await vi.runAllTimersAsync();

      // Assert
      expect(store.getState().agents).toEqual({ coder: { name: 'coder' } });
      expect(fixture.calls).toContainEqual([
        'validate',
        { definition: DEFINITION, cwd: '/work/app' },
      ]);
    });

    it('saves a renamed workflow as a new file, then deletes the old one', async () => {
      // Arrange
      await store.getState().editWorkflow({ name: 'feature', scope: 'project', problems: 0 });
      const renamed = { ...DEFINITION, name: 'feature-2' };
      store.getState().changeWorkflow(renamed);

      // Act
      await store.getState().saveWorkflow();

      // Assert
      expect(
        fixture.calls.filter(([name]) => name === 'save' || name === 'delete-workflow'),
      ).toEqual([
        ['save', { cwd: '/work/app', scope: 'project', definition: renamed, revision: null }],
        ['delete-workflow', { cwd: '/work/app', name: 'feature', scope: 'project' }],
      ]);
      expect(unsaved(store.getState().editor)).toBe(false);
    });

    it('asks before closing with unsaved changes and keeps them when the screen hides', async () => {
      // Arrange
      await store.getState().editWorkflow({ name: 'feature', scope: 'project', problems: 0 });
      store.getState().changeWorkflow({ ...DEFINITION, description: 'новое' });

      // Act
      store.getState().hide();
      await store.getState().show();
      store.getState().closeEditor();

      // Assert
      expect(store.getState().editor?.definition.description).toBe('новое');
      expect(fixture.confirm?.title).toBe('Закрыть без сохранения?');
      await fixture.confirm?.onConfirm();
      expect(store.getState().editor).toBeNull();
    });

    it('opens another workflow from the sidebar only after unsaved changes are let go', async () => {
      // Arrange
      await store.getState().editWorkflow({ name: 'feature', scope: 'project', problems: 0 });
      store.getState().changeWorkflow({ ...DEFINITION, description: 'новое' });
      fixture.workflow = {
        ...FEATURE,
        name: 'other',
        definition: { ...DEFINITION, name: 'other' },
      };

      // Act
      store.getState().openWorkflow({ name: 'other', scope: 'project', problems: 0 }, 'yaml');

      // Assert
      expect(store.getState().editor?.definition.description).toBe('новое');
      await fixture.confirm?.onConfirm();
      expect(store.getState().open).toBe(true);
      expect(store.getState().editor?.saved.name).toBe('other');
      expect(store.getState().editor?.view).toBe('yaml');
    });

    it('shows the open workflow again from the sidebar without asking or reloading it', async () => {
      // Arrange
      await store.getState().editWorkflow({ name: 'feature', scope: 'project', problems: 0 });
      store.getState().changeWorkflow({ ...DEFINITION, description: 'новое' });
      store.getState().hide();

      // Act
      store.getState().openWorkflow({ name: 'feature', scope: 'project', problems: 0 });

      // Assert
      expect(fixture.confirm).toBeNull();
      expect(store.getState().open).toBe(true);
      expect(store.getState().editor?.definition.description).toBe('новое');
    });

    it('asks before a save drops the comments of the file, then saves over its revision', async () => {
      // Arrange
      fixture.workflow = { ...FEATURE, comments: true };
      await store.getState().editWorkflow({ name: 'feature', scope: 'project', problems: 0 });

      // Act
      await store.getState().saveWorkflow();
      const before = fixture.calls.some(([name]) => name === 'save');
      await fixture.confirm?.onConfirm();
      fixture.confirm = null;
      await store.getState().saveWorkflow();

      // Assert
      expect(before).toBe(false);
      expect(fixture.calls.filter(([name]) => name === 'save').map(([, params]) => params)).toEqual(
        [
          { cwd: '/work/app', scope: 'project', definition: DEFINITION, revision: 'r' },
          { cwd: '/work/app', scope: 'project', definition: DEFINITION, revision: 'r+' },
        ],
      );
      expect(fixture.confirm).toBeNull();
    });
  });
});
