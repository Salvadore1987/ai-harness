import { createStore, type StoreApi } from 'zustand/vanilla';
import { isHarnessFailure, type HarnessApi } from '@shared/api';
import type {
  ToolSummary,
  Workflow,
  WorkflowDefinition,
  WorkflowProblem,
  WorkflowRun,
  WorkflowRunEvent,
  WorkflowRunStatus,
  WorkflowRunSummary,
  WorkflowScope,
  WorkflowSummary,
} from '@shared/protocol';
import { emptyWorkflow, freeWorkflowName } from '../lib/workflowEditor';
import { failedNode, runFailures, type FolderAgents } from '../lib/workflows';
import { contextCwd, type WorkspaceStore } from './workspace';

/** A workflow open in the editor. */
export interface WorkflowEditor {
  /** Folder of the context the workflow was opened in. */
  cwd: string;
  scope: WorkflowScope;
  /** Revision the next save is based on; `null` until a new workflow is first saved. */
  revision: string | null;
  /** The file had YAML comments: the first save asks before dropping them. */
  comments: boolean;
  definition: WorkflowDefinition;
  /** The definition as last saved, to tell unsaved changes. */
  saved: WorkflowDefinition;
  /** Problems of `workflow.validate` for `definition`. */
  problems: WorkflowProblem[];
  selected: string | null;
  /** Tools a node may get, MCP ones included. */
  tools: ToolSummary[];
  /** The canvas or the YAML text of the file. */
  view: EditorView;
}

export type EditorView = 'graph' | 'yaml';

/** Wait after an edit before the graph is checked again. */
const VALIDATE_DELAY_MS = 250;

/** The editor holds changes that are not in the file. */
/** A working run with its folder and the name the sidebar shows for it. */
export type LiveRun = WorkflowRunSummary & { cwd: string; project: string };

export function unsaved(editor: WorkflowEditor | null): boolean {
  return editor !== null && JSON.stringify(editor.definition) !== JSON.stringify(editor.saved);
}

export interface WorkflowsState {
  /** The Workflows screen replaces the chat. */
  open: boolean;
  workflows: WorkflowSummary[];
  runs: WorkflowRunSummary[];
  /**
   * Runs that work or wait for a decision, in the chats and in every project: the sidebar shows
   * them on any screen, and the list shows those of other projects.
   */
  live: LiveRun[];
  /** The workflow of the start dialog, with its definition. */
  launch: Workflow | null;
  /** The run on screen; `null` shows the list. */
  run: WorkflowRun | null;
  /** What the agents of the open run did: stored events, then live fragments. */
  events: WorkflowRunEvent[];
  /** Node the panel shows; `null` — no panel. */
  selected: string | null;
  /** The panel shows the failures of the selected node, when it has any, not its answer. */
  errorsOpen: boolean;
  /** The workflow being edited; kept while the screen is hidden, so no change is lost. */
  editor: WorkflowEditor | null;
  /** Agents the folder of the editor sees. */
  agents: FolderAgents;
  busy: boolean;
  error: string | null;

  show(): Promise<void>;
  hide(): void;
  refresh(): Promise<void>;
  /** Loads the workflow and opens the start dialog with its summary. */
  prepareLaunch(workflow: WorkflowSummary): Promise<void>;
  closeLaunch(): void;
  /** Agents a folder sees, those with a readable file; none, with `error`, if refused. */
  agentsOf(cwd: string): Promise<FolderAgents>;
  /** Reads the agents for the editor and checks the graph with them: both may have changed. */
  refreshAgents(): Promise<void>;
  /**
   * Starts the workflow of the dialog with the task in the project folder and shows the run. A
   * run always works in a project, never in the chats folder.
   */
  launchRun(input: string, project: string): Promise<void>;
  openRun(runId: string): Promise<void>;
  closeRun(): void;
  /** Opens the Workflows screen on the run, from any screen. */
  showRun(runId: string): Promise<void>;
  /** Reloads `live`. */
  loadLive(): Promise<void>;
  /** `null` closes the panel of the node. */
  select(nodeId: string | null): void;
  /** Shows the failures of the selected node instead of its answer. */
  showErrors(open: boolean): void;
  decide(nodeId: string, outcome: string, comment: string): Promise<void>;
  cancel(): Promise<void>;
  resume(): Promise<void>;
  /** Asks to confirm, then deletes the stored run. */
  requestDeleteRun(run: WorkflowRunSummary): void;
  /** Opens the editor on a new workflow of the project, or a global one in the chats. */
  createWorkflow(): Promise<void>;
  editWorkflow(workflow: WorkflowSummary, view?: EditorView): Promise<void>;
  setView(view: EditorView): void;
  /** Reads the workflows of the context for the sidebar; a failure keeps the last list. */
  loadWorkflows(): Promise<void>;
  /**
   * From the sidebar: shows the screen and opens the workflow in the editor, starts it or
   * creates one. Unsaved changes of another workflow ask first.
   */
  openWorkflow(workflow: WorkflowSummary, view?: EditorView): void;
  startWorkflow(workflow: WorkflowSummary): void;
  newWorkflow(): void;
  /** Puts a changed definition in the editor and checks it again shortly after. */
  changeWorkflow(definition: WorkflowDefinition): void;
  /** Where a new workflow is saved. */
  setScope(scope: WorkflowScope): void;
  selectNode(nodeId: string | null): void;
  /** Saves the editor; a file with comments asks first, as they are lost. */
  saveWorkflow(): Promise<void>;
  /** Closes the editor; unsaved changes ask first. */
  closeEditor(): void;
  /** Asks to confirm, then deletes the workflow file. */
  requestDeleteWorkflow(workflow: WorkflowSummary): void;
  dismiss(): void;
}

export type WorkflowsStore = StoreApi<WorkflowsState>;

export function createWorkflowsStore(api: HarnessApi, workspace: WorkspaceStore): WorkflowsStore {
  let replayEarly = (): void => undefined;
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

    let validation: ReturnType<typeof setTimeout> | undefined;

    function scheduleValidation(): void {
      clearTimeout(validation);
      validation = setTimeout(() => {
        const draft = get().editor;
        if (draft === null) {
          return;
        }
        const { definition, cwd } = draft;
        api.workflow
          .validate({ definition, cwd })
          .then(({ problems }) => {
            const editor = get().editor;
            // A result for an older draft would put problems on nodes that changed since.
            if (editor?.definition === definition) {
              set({ editor: { ...editor, problems } });
            }
          })
          .catch((error: unknown) => set({ error: describe(error) }));
      }, VALIDATE_DELAY_MS);
    }

    async function openEditor(
      editor: Omit<WorkflowEditor, 'tools' | 'view'>,
      view: EditorView = 'graph',
    ): Promise<void> {
      const { tools } = await api.tools.list({});
      set({ editor: { ...editor, tools, view }, run: null, events: [], selected: null });
    }

    /** Shows the screen, then acts; unsaved changes of the editor are dropped only if agreed. */
    function leaveEditor(action: () => Promise<void>): void {
      const go = async (): Promise<void> => {
        set({ open: true });
        await action();
      };
      if (!unsaved(get().editor)) {
        void go();
        return;
      }
      workspace.getState().requestConfirm({
        title: 'Закрыть без сохранения?',
        message: 'Изменения сценария не сохранены и будут потеряны.',
        confirmLabel: 'Не сохранять',
        danger: true,
        onConfirm: go,
      });
    }

    async function loadWorkflows(): Promise<void> {
      const folder = contextCwd(workspace.getState());
      if (folder === null) {
        return;
      }
      try {
        const { workflows } = await api.workflow.list({ cwd: folder });
        set({ workflows });
      } catch {
        // The sidebar keeps the last known workflows.
      }
    }

    /** Finds the working runs of the chats and of every project; a failure keeps the last list. */
    async function loadLive(): Promise<void> {
      const { chatsDirectory, prefs } = workspace.getState();
      const folders = [
        ...(chatsDirectory === null ? [] : [{ path: chatsDirectory, name: 'Чаты' }]),
        ...prefs.projects,
      ];
      try {
        const lists = await Promise.all(
          folders.map((folder) => api.workflowRun.list({ cwd: folder.path })),
        );
        set({
          live: lists.flatMap((list, index) =>
            list.runs
              .filter((run) => isLive(run.status))
              .map((run) => ({
                ...run,
                cwd: folders[index]?.path ?? '',
                project: folders[index]?.name ?? '',
              })),
          ),
        });
      } catch {
        // The sidebar keeps the last known runs.
      }
    }

    async function writeWorkflow(): Promise<void> {
      const editor = get().editor;
      if (editor === null) {
        return;
      }
      const { definition } = editor;
      // A renamed workflow goes to a new file; the server refuses a name that is taken.
      const renamed = editor.revision !== null && definition.name !== editor.saved.name;
      await attempt(async () => {
        const { revision, problems } = await api.workflow.save({
          cwd: editor.cwd,
          scope: editor.scope,
          definition,
          revision: renamed ? null : editor.revision,
        });
        if (renamed) {
          await api.workflow.delete({
            cwd: editor.cwd,
            name: editor.saved.name,
            scope: editor.scope,
          });
        }
        const current = get().editor ?? editor;
        set({
          editor: {
            ...current,
            revision,
            comments: false,
            saved: definition,
            ...(current.definition === definition ? { problems } : {}),
          },
        });
        const { workflows } = await api.workflow.list({ cwd: cwd() });
        set({ workflows });
      });
    }

    /**
     * Shows a run as running after `decide` or `resume`, unless its notifications came first:
     * they may overtake the answer, and the snapshot taken before the request is older.
     */
    function markRunning(before: WorkflowRun): void {
      if (get().run === before) {
        set({ run: { ...before, status: 'running' } });
      }
    }

    async function resumeRun(run: WorkflowRun, reload: boolean): Promise<void> {
      await attempt(async () => {
        await api.workflowRun.resume({ runId: run.runId, reload });
        markRunning(run);
      });
    }

    /** The agents among those of the run whose files have another revision now. */
    async function changedAgents({ cwd, agents }: WorkflowRun): Promise<string[]> {
      const changed = await Promise.all(
        Object.entries(agents).map(([name, revision]) =>
          api.agent.get({ cwd, name }).then(
            (agent) => agent.revision !== revision,
            // A deleted agent has no new version to go on with.
            () => false,
          ),
        ),
      );
      return Object.keys(agents).filter((_, index) => changed[index]);
    }

    /** The file of the run has another revision now; an old run or a lost file tells no. */
    async function fileChanged(run: WorkflowRun): Promise<boolean> {
      if (run.scope === undefined || run.revision === undefined) {
        return false;
      }
      try {
        const workflow = await api.workflow.get({
          cwd: run.cwd,
          name: run.workflowName,
          scope: run.scope,
        });
        return workflow.revision !== run.revision;
      } catch {
        return false;
      }
    }

    async function loadRun(runId: string): Promise<void> {
      const { run, events } = await api.workflowRun.get({ runId });
      const waiting = run.active.find((id) => run.nodes[id]?.status === 'waiting');
      set({
        run,
        events,
        selected: waiting ?? failedNode(run) ?? get().selected ?? run.active[0] ?? null,
        errorsOpen: runFailures(run, events).length > 0,
      });
    }

    return {
      open: false,
      workflows: [],
      runs: [],
      live: [],
      launch: null,
      run: null,
      events: [],
      selected: null,
      errorsOpen: false,
      editor: null,
      agents: {},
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
            loadLive(),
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

      async agentsOf(folder) {
        try {
          const { agents } = await api.agent.list({ cwd: folder });
          const read = await Promise.all(
            agents
              .filter((agent) => !agent.overridden && agent.error === undefined)
              .map(({ name, scope }) => api.agent.get({ cwd: folder, name, scope })),
          );
          return Object.fromEntries(
            read.flatMap(({ name, definition }) =>
              definition === undefined ? [] : [[name, definition]],
            ),
          );
        } catch (error) {
          set({ error: describe(error) });
          return {};
        }
      },

      async refreshAgents() {
        const folder = get().editor?.cwd;
        if (folder === undefined) {
          return;
        }
        const agents = await get().agentsOf(folder);
        if (get().editor?.cwd === folder) {
          set({ agents });
          scheduleValidation();
        }
      },

      async launchRun(input, project) {
        const launch = get().launch;
        if (launch?.definition === undefined) {
          return;
        }
        const definition = launch.definition;
        await attempt(async () => {
          const folder = project;
          const { runId } = await api.workflowRun.start({ cwd: folder, name: launch.name, input });
          // The run is built here, not read back; notifications that came first are replayed.
          clearTimeout(validation);
          // A start from the editor shows the run; the editor holds a saved workflow then.
          set({
            launch: null,
            editor: null,
            events: [],
            selected: definition.start ?? null,
            run: {
              runId,
              workflowName: launch.name,
              definition,
              agents: {},
              cwd: folder,
              input,
              status: 'running',
              active: definition.start === undefined ? [] : [definition.start],
              nodes: {},
              startedAt: new Date().toISOString(),
            },
          });
          replayEarly();
        });
        await loadLive();
      },

      async openRun(runId) {
        await attempt(() => loadRun(runId));
      },

      async showRun(runId) {
        set({ open: true });
        await attempt(() => loadRun(runId));
      },

      loadLive,

      closeRun() {
        set({ run: null, events: [], selected: null });
        void get().refresh();
      },

      select(selected) {
        set({ selected });
      },

      showErrors(errorsOpen) {
        set({ errorsOpen });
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
          markRunning(run);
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
        // A run started here does not know the revisions: the harness does.
        const stored = await api.workflowRun.get({ runId: run.runId }).then(
          (read) => read.run,
          () => run,
        );
        const [file, agents] = await Promise.all([fileChanged(stored), changedAgents(stored)]);
        if (!file && agents.length === 0) {
          await resumeRun(run, false);
          return;
        }
        const changed = [
          ...(file ? [`workflow ${run.workflowName}`] : []),
          ...agents.map((name) => `агент ${name}`),
        ].join(', ');
        workspace.getState().requestConfirm({
          title: file ? 'Сценарий изменён после старта' : 'Агент изменён после старта',
          message:
            `После старта запуска правили: ${changed}. Продолжить по новой версии? ` +
            'Узлы, которые запуск уже прошёл, должны в ней остаться.',
          confirmLabel: 'По новой версии',
          danger: false,
          onConfirm: () => resumeRun(run, true),
          alternative: { label: 'Как при старте', onChoose: () => resumeRun(run, false) },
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

      async createWorkflow() {
        await attempt(async () => {
          const definition = emptyWorkflow(
            freeWorkflowName(get().workflows.map((workflow) => workflow.name)),
          );
          await openEditor({
            cwd: cwd(),
            scope: workspace.getState().prefs.activeProject === null ? 'global' : 'project',
            revision: null,
            comments: false,
            definition,
            saved: definition,
            problems: [],
            selected: null,
          });
        });
      },

      async editWorkflow({ name, scope }, view = 'graph') {
        await attempt(async () => {
          const folder = cwd();
          const workflow = await api.workflow.get({ cwd: folder, name, scope });
          if (workflow.definition === undefined) {
            throw new Error(`Файл ${name} не прочитан: ${workflow.error ?? ''}`);
          }
          await openEditor(
            {
              cwd: folder,
              scope,
              revision: workflow.revision,
              comments: workflow.comments,
              definition: workflow.definition,
              saved: workflow.definition,
              problems: workflow.problems,
              selected: workflow.definition.start ?? null,
            },
            view,
          );
        });
      },

      setView(view) {
        const editor = get().editor;
        if (editor !== null) {
          set({ editor: { ...editor, view } });
        }
      },

      loadWorkflows,

      openWorkflow(workflow, view = 'graph') {
        const editor = get().editor;
        if (
          editor !== null &&
          editor.revision !== null &&
          editor.saved.name === workflow.name &&
          editor.scope === workflow.scope
        ) {
          // The open file keeps its unsaved changes; only the run over it gives way.
          set({ open: true, run: null, events: [], editor: { ...editor, view } });
          return;
        }
        leaveEditor(() => get().editWorkflow(workflow, view));
      },

      startWorkflow(workflow) {
        leaveEditor(() => get().prepareLaunch(workflow));
      },

      newWorkflow() {
        leaveEditor(() => get().createWorkflow());
      },

      changeWorkflow(definition) {
        const editor = get().editor;
        if (editor !== null) {
          set({ editor: { ...editor, definition } });
          scheduleValidation();
        }
      },

      setScope(scope) {
        const editor = get().editor;
        if (editor?.revision === null) {
          set({ editor: { ...editor, scope } });
        }
      },

      selectNode(nodeId) {
        const editor = get().editor;
        if (editor !== null) {
          set({ editor: { ...editor, selected: nodeId } });
        }
      },

      async saveWorkflow() {
        const editor = get().editor;
        if (editor === null) {
          return;
        }
        if (!editor.comments) {
          await writeWorkflow();
          return;
        }
        workspace.getState().requestConfirm({
          title: 'Сохранить без комментариев?',
          message:
            'В файле есть комментарии YAML. Редактор переписывает файл целиком, и они будут потеряны.',
          confirmLabel: 'Сохранить',
          danger: true,
          onConfirm: writeWorkflow,
        });
      },

      closeEditor() {
        const close = (): Promise<void> => {
          clearTimeout(validation);
          set({ editor: null });
          return get().refresh();
        };
        if (!unsaved(get().editor)) {
          void close();
          return;
        }
        workspace.getState().requestConfirm({
          title: 'Закрыть без сохранения?',
          message: 'Изменения сценария не сохранены и будут потеряны.',
          confirmLabel: 'Не сохранять',
          danger: true,
          onConfirm: close,
        });
      },

      requestDeleteWorkflow({ name, scope }) {
        workspace.getState().requestConfirm({
          title: 'Удалить сценарий?',
          message: `Файл ${name}.yml будет удалён. Запуски этого сценария останутся.`,
          confirmLabel: 'Удалить',
          danger: true,
          onConfirm: async () => {
            await attempt(async () => {
              await api.workflow.delete({ cwd: cwd(), name, scope });
              if (get().editor?.revision !== null && get().editor?.definition.name === name) {
                clearTimeout(validation);
                set({ editor: null });
              }
            });
            await get().refresh();
          },
        });
      },

      dismiss() {
        set({ error: null });
      },
    };
  });

  // Notifications of a run being started may come before the answer that names it.
  let early: (() => void)[] = [];
  function held(runId: string, replay: () => void): boolean {
    if (store.getState().run?.runId === runId) {
      return false;
    }
    if (store.getState().launch !== null) {
      early.push(replay);
    }
    return true;
  }
  replayEarly = () => {
    const pending = early;
    early = [];
    pending.forEach((replay) => replay());
  };

  /** Keeps the sidebar's working runs in step; an unknown working run reloads them. */
  function followLive(change: { runId: string; status: WorkflowRunStatus }): void {
    const { live } = store.getState();
    if (!live.some((run) => run.runId === change.runId)) {
      if (isLive(change.status)) {
        void store.getState().loadLive();
      }
      return;
    }
    store.setState({
      live: isLive(change.status)
        ? live.map((run) => (run.runId === change.runId ? { ...run, status: change.status } : run))
        : live.filter((run) => run.runId !== change.runId),
    });
  }

  api.on('workflow.run.changed', function onChanged(change) {
    followLive(change);
    if (held(change.runId, () => onChanged(change))) {
      return;
    }
    const run = store.getState().run;
    if (run === null) {
      return;
    }
    const { status, active, nodes, result } = change;
    // A decision to take or a failure to read: show it without a click.
    const failed = failedNode({ nodes });
    const shown = active.find((id) => nodes[id]?.status === 'waiting') ?? failed;
    store.setState({
      run: { ...run, status, active, nodes, ...(result === undefined ? {} : { result }) },
      ...(shown === undefined ? {} : { selected: shown }),
      ...(failed !== undefined && failedNode(run) === undefined ? { errorsOpen: true } : {}),
    });
  });

  api.on('workflow.run.event', function onEvent(event) {
    if (!held(event.runId, () => onEvent(event))) {
      store.setState({
        events: [...store.getState().events, event],
        ...(event.kind === 'failure' ? { errorsOpen: true } : {}),
      });
    }
  });

  // Opening a session goes back to the chat; another project shows its own workflows.
  workspace.subscribe((state, previous) => {
    if (state.session !== previous.session && store.getState().open) {
      store.getState().hide();
    } else if (state.connected && !previous.connected) {
      void (store.getState().open
        ? store.getState().refresh()
        : Promise.all([store.getState().loadLive(), store.getState().loadWorkflows()]));
      return;
    }
    if (state.connected && contextCwd(state) !== contextCwd(previous)) {
      void store.getState().loadWorkflows();
    }
  });

  return store;
}

/** A run that still works or waits for a decision. */
function isLive(status: WorkflowRunStatus): boolean {
  return status === 'running' || status === 'waiting';
}

function describe(error: unknown): string {
  if (isHarnessFailure(error)) {
    return error.message;
  }
  return error instanceof Error ? error.message : String(error);
}
