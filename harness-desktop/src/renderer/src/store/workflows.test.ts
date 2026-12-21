import { beforeEach, describe, expect, it } from 'vitest';
import { createStore } from 'zustand/vanilla';
import type { HarnessApi } from '@shared/api';
import type {
  NotificationMap,
  Workflow,
  WorkflowDefinition,
  WorkflowRun,
  WorkflowRunSummary,
} from '@shared/protocol';
import { createWorkflowsStore, type WorkflowsStore } from './workflows';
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
  stored: WorkflowRun = {
    ...SUMMARY,
    definition: DEFINITION,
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
    prefs: { activeProject: '/work/app' },
    requestConfirm: (request: ConfirmRequest) => {
      this.confirm = request;
    },
  }));

  private call<T>(name: string, params: unknown, result: T): Promise<T> {
    this.calls.push([name, params]);
    return Promise.resolve(result);
  }

  readonly api = {
    on: (method: string, listener: (params: unknown) => void) => {
      this.listeners.set(method, listener);
      return () => undefined;
    },
    workflow: {
      list: (params: unknown) => this.call('list', params, { workflows: [] }),
      get: (params: unknown) => this.call('get', params, FEATURE),
    },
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
    await store.getState().launchRun('Кнопка');
    fixture.emit('workflow.run.event', {
      runId: 'run-1',
      nodeId: 'plan',
      visit: 1,
      kind: 'content',
      text: 'План',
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
    expect(fixture.calls.slice(0, 4)).toEqual([
      ['list', { cwd: '/work/app' }],
      ['runs', { cwd: '/work/app' }],
      ['get', { cwd: '/work/app', name: 'feature', scope: 'project' }],
      ['start', { cwd: '/work/app', name: 'feature', input: 'Кнопка' }],
    ]);
    expect(store.getState()).toMatchObject({
      launch: null,
      selected: 'approve',
      run: { runId: 'run-1', status: 'waiting', active: ['approve'], input: 'Кнопка' },
    });
    expect(store.getState().events.map((event) => event.text)).toEqual(['План']);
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
});
