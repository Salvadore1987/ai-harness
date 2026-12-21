import { createStore, type StoreApi } from 'zustand/vanilla';
import { isHarnessFailure, type HarnessApi } from '@shared/api';
import type {
  Workflow,
  WorkflowRun,
  WorkflowRunEvent,
  WorkflowRunSummary,
  WorkflowSummary,
} from '@shared/protocol';
import { contextCwd, type WorkspaceStore } from './workspace';

export interface WorkflowsState {
  /** The Workflows screen replaces the chat. */
  open: boolean;
  workflows: WorkflowSummary[];
  runs: WorkflowRunSummary[];
  /** The workflow of the start dialog, with its definition. */
  launch: Workflow | null;
  /** The run on screen; `null` shows the list. */
  run: WorkflowRun | null;
  /** What the agents of the open run did: stored events, then live fragments. */
  events: WorkflowRunEvent[];
  /** Node whose feed the panel shows. */
  selected: string | null;
  busy: boolean;
  error: string | null;

  show(): Promise<void>;
  hide(): void;
  refresh(): Promise<void>;
  /** Loads the workflow and opens the start dialog with its summary. */
  prepareLaunch(workflow: WorkflowSummary): Promise<void>;
  closeLaunch(): void;
  /** Starts the workflow of the dialog with the task and shows the run. */
  launchRun(input: string): Promise<void>;
  openRun(runId: string): Promise<void>;
  closeRun(): void;
  select(nodeId: string): void;
  decide(nodeId: string, outcome: string, comment: string): Promise<void>;
  cancel(): Promise<void>;
  resume(): Promise<void>;
  /** Asks to confirm, then deletes the stored run. */
  requestDeleteRun(run: WorkflowRunSummary): void;
  dismiss(): void;
}

export type WorkflowsStore = StoreApi<WorkflowsState>;

export function createWorkflowsStore(api: HarnessApi, workspace: WorkspaceStore): WorkflowsStore {
  const store = createStore<WorkflowsState>()((set, get) => {
    function cwd(): string {
      const folder = contextCwd(workspace.getState());
      if (folder === null) {
        throw new Error('Папка чатов ещё не известна: дождитесь подключения harness');
      }
      return folder;
    }

    /** Runs an action; a refusal becomes `error` and gives `false`. */
    async function attempt(action: () => Promise<void>): Promise<boolean> {
      set({ busy: true, error: null });
      try {
        await action();
        return true;
      } catch (error) {
        set({ error: describe(error) });
        return false;
      } finally {
        set({ busy: false });
      }
    }

    async function loadRun(runId: string): Promise<void> {
      const { run, events } = await api.workflowRun.get({ runId });
      const waiting = run.active.find((id) => run.nodes[id]?.status === 'waiting');
      set({ run, events, selected: waiting ?? get().selected ?? run.active[0] ?? null });
    }

    return {
      open: false,
      workflows: [],
      runs: [],
      launch: null,
      run: null,
      events: [],
      selected: null,
      busy: false,
      error: null,

      async show() {
        set({ open: true });
        await get().refresh();
      },

      hide() {
        set({ open: false, launch: null });
      },

      async refresh() {
        await attempt(async () => {
          const folder = cwd();
          const [{ workflows }, { runs }] = await Promise.all([
            api.workflow.list({ cwd: folder }),
            api.workflowRun.list({ cwd: folder }),
          ]);
          set({ workflows, runs });
        });
      },

      async prepareLaunch({ name, scope }) {
        await attempt(async () => {
          set({ launch: await api.workflow.get({ cwd: cwd(), name, scope }) });
        });
      },

      closeLaunch() {
        set({ launch: null });
      },

      async launchRun(input) {
        const launch = get().launch;
        if (launch?.definition === undefined) {
          return;
        }
        const definition = launch.definition;
        await attempt(async () => {
          const folder = cwd();
          const { runId } = await api.workflowRun.start({ cwd: folder, name: launch.name, input });
          // Notifications follow the answer: the run is built here, not read back, so none is lost.
          set({
            launch: null,
            events: [],
            selected: definition.start ?? null,
            run: {
              runId,
              workflowName: launch.name,
              definition,
              cwd: folder,
              input,
              status: 'running',
              active: definition.start === undefined ? [] : [definition.start],
              nodes: {},
              startedAt: new Date().toISOString(),
            },
          });
        });
      },

      async openRun(runId) {
        await attempt(() => loadRun(runId));
      },

      closeRun() {
        set({ run: null, events: [], selected: null });
        void get().refresh();
      },

      select(selected) {
        set({ selected });
      },

      async decide(nodeId, outcome, comment) {
        const run = get().run;
        if (run === null) {
          return;
        }
        await attempt(async () => {
          await api.workflowRun.decide({
            runId: run.runId,
            nodeId,
            outcome,
            ...(comment.trim() === '' ? {} : { comment: comment.trim() }),
          });
          set({ run: { ...run, status: 'running' } });
        });
      },

      async cancel() {
        const run = get().run;
        if (run === null) {
          return;
        }
        await attempt(async () => {
          await api.workflowRun.cancel({ runId: run.runId });
          // A waiting run stops without a notification: read its state back.
          if (run.status === 'waiting') {
            await loadRun(run.runId);
          }
        });
      },

      async resume() {
        const run = get().run;
        if (run === null) {
          return;
        }
        await attempt(async () => {
          await api.workflowRun.resume({ runId: run.runId });
          set({ run: { ...run, status: 'running' } });
        });
      },

      requestDeleteRun({ runId, input }) {
        workspace.getState().requestConfirm({
          title: 'Удалить запуск?',
          message: `Запуск «${input}» и ленты его узлов будут удалены. Файлы проекта останутся.`,
          confirmLabel: 'Удалить',
          danger: true,
          onConfirm: async () => {
            const deleted = await attempt(async () => {
              await api.workflowRun.delete({ runId });
            });
            if (deleted && get().run?.runId === runId) {
              set({ run: null, events: [], selected: null });
            }
            await get().refresh();
          },
        });
      },

      dismiss() {
        set({ error: null });
      },
    };
  });

  api.on('workflow.run.changed', (change) => {
    const run = store.getState().run;
    if (run?.runId !== change.runId) {
      return;
    }
    const { status, active, nodes, result } = change;
    const waiting = active.find((id) => nodes[id]?.status === 'waiting');
    store.setState({
      run: { ...run, status, active, nodes, ...(result === undefined ? {} : { result }) },
      ...(waiting === undefined ? {} : { selected: waiting }),
    });
  });

  api.on('workflow.run.event', (event) => {
    if (store.getState().run?.runId === event.runId) {
      store.setState({ events: [...store.getState().events, event] });
    }
  });

  // Opening a session goes back to the chat; another project shows its own workflows.
  workspace.subscribe((state, previous) => {
    if (state.session !== previous.session && store.getState().open) {
      store.getState().hide();
    } else if (state.connected && !previous.connected && store.getState().open) {
      void store.getState().refresh();
    }
  });

  return store;
}

function describe(error: unknown): string {
  if (isHarnessFailure(error)) {
    return error.message;
  }
  return error instanceof Error ? error.message : String(error);
}
