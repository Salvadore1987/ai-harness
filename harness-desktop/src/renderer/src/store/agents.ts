import { createStore, type StoreApi } from 'zustand/vanilla';
import { isHarnessFailure, type HarnessApi } from '@shared/api';
import {
  RpcErrorCode,
  type Agent,
  type AgentDefinition,
  type AgentProblem,
  type AgentScope,
  type AgentSummary,
  type SkillSummary,
} from '@shared/protocol';
import { emptyAgent, freeAgentName, sameAgent } from '../lib/agents';
import type { WorkflowsStore } from './workflows';
import { contextCwd, isChatContext, type WorkspaceStore } from './workspace';

/** An agent open in the form. */
export interface AgentEditor {
  /** Folder of the context the agent was opened in. */
  cwd: string;
  scope: AgentScope;
  /** Revision the next save is based on; `null` until a new agent is first saved. */
  revision: string | null;
  definition: AgentDefinition;
  /** The definition as last saved, to tell unsaved changes. */
  saved: AgentDefinition;
  /** Problems of `agent.validate` for `definition`. */
  problems: AgentProblem[];
  /** Workflows that name the agent as it was opened. */
  workflows: string[];
  /** Skills the folder sees. */
  skills: SkillSummary[];
}

type AgentReference = Pick<AgentSummary, 'name' | 'scope'>;

/** Wait after an edit before the agent is checked again. */
const VALIDATE_DELAY_MS = 250;

/** The form holds changes that are not in the file. */
export function unsavedAgent(editor: AgentEditor | null): boolean {
  return editor !== null && !sameAgent(editor.definition, editor.saved);
}

/** A stored agent got another name: saving moves it to a new file. */
export function renamedAgent(editor: AgentEditor): boolean {
  return editor.revision !== null && editor.definition.name !== editor.saved.name;
}

export interface AgentsState {
  /** The Agents screen replaces the chat. */
  open: boolean;
  agents: AgentSummary[];
  /** The agent being edited; kept while the screen is hidden, so no change is lost. */
  editor: AgentEditor | null;
  busy: boolean;
  error: string | null;

  show(): Promise<void>;
  hide(): void;
  refresh(): Promise<void>;
  /** Reads the list for the sidebar; a failure keeps the last one. */
  loadAgents(): Promise<void>;
  /** Opens the form on a new agent of the project, or a global one in the chats. */
  createAgent(): Promise<void>;
  editAgent(agent: AgentReference): Promise<void>;
  /** Opens the form on an unsaved copy under a free name. */
  duplicateAgent(agent: AgentReference): Promise<void>;
  /** From the sidebar: shows the form; unsaved changes of another agent ask first. */
  openAgent(agent: AgentReference): void;
  newAgent(): void;
  copyAgent(agent: AgentReference): void;
  /** Asks for a file and opens the form with its agent, not stored yet. */
  importAgent(): Promise<void>;
  /** Puts a changed agent in the form and checks it again shortly after. */
  changeAgent(definition: AgentDefinition): void;
  /** Where a new agent is saved. */
  setScope(scope: AgentScope): void;
  /** Saves the form; a file that is taken or was changed since asks before it is replaced. */
  saveAgent(): Promise<void>;
  /** Closes the form; unsaved changes ask first. */
  closeEditor(): void;
  /** Asks to confirm, naming the workflows that use the agent, then deletes its file. */
  requestDelete(agent: AgentReference): Promise<void>;
  /** Saves a copy of the stored file; `modelInherit` hides the model Claude Code does not know. */
  exportAgent(modelInherit: boolean): Promise<void>;
  /** Saves one document about all agents of the context. */
  exportDocument(): Promise<void>;
  dismiss(): void;
}

export type AgentsStore = StoreApi<AgentsState>;

/** Agents of the context and the one being edited; its screen and Workflows are never both open. */
export function createAgentsStore(
  api: HarnessApi,
  workspace: WorkspaceStore,
  workflows: WorkflowsStore,
): AgentsStore {
  const store = createStore<AgentsState>()((set, get) => {
    function cwd(): string {
      const folder = contextCwd(workspace.getState());
      if (folder === null) {
        throw new Error('Папка чатов ещё не известна: дождитесь подключения harness');
      }
      return folder;
    }

    /** Runs an action; a refusal becomes `error`. */
    async function attempt(action: () => Promise<void>): Promise<void> {
      set({ busy: true, error: null });
      try {
        await action();
      } catch (error) {
        set({ error: describe(error) });
      } finally {
        set({ busy: false });
      }
    }

    let validation: ReturnType<typeof setTimeout> | undefined;

    function scheduleValidation(): void {
      clearTimeout(validation);
      validation = setTimeout(() => {
        const checked = get().editor;
        if (checked === null) {
          return;
        }
        const { definition } = checked;
        api.agent
          .validate({ cwd: checked.cwd, definition })
          .then(({ problems }) => {
            const editor = get().editor;
            // A result for an older draft would put problems on fields that changed since.
            if (editor?.definition === definition) {
              set({ editor: { ...editor, problems } });
            }
          })
          .catch((error: unknown) => set({ error: describe(error) }));
      }, VALIDATE_DELAY_MS);
    }

    async function openEditor(editor: Omit<AgentEditor, 'skills'>): Promise<void> {
      const { skills } = await api.skills.list({ cwd: editor.cwd });
      set({ editor: { ...editor, skills } });
    }

    /** Opens the form on an agent that is not stored yet. */
    function openNew(
      definition: AgentDefinition,
      saved: AgentDefinition,
      problems: AgentProblem[],
      scope?: AgentScope,
    ): Promise<void> {
      return openEditor({
        cwd: cwd(),
        scope: scope ?? (isChatContext(workspace.getState()) ? 'global' : 'project'),
        revision: null,
        definition,
        saved,
        problems,
        workflows: [],
      });
    }

    async function read({ name, scope }: AgentReference): Promise<{
      agent: Agent;
      definition: AgentDefinition;
    }> {
      const agent = await api.agent.get({ cwd: cwd(), name, scope });
      if (agent.definition === undefined) {
        throw new Error(`Файл ${name} не прочитан: ${agent.error ?? ''}`);
      }
      return { agent, definition: agent.definition };
    }

    async function loadAgents(): Promise<void> {
      const folder = cwd();
      const { agents } = await api.agent.list({ cwd: folder });
      // The answer for a folder that was left would replace the agents of the current one.
      if (contextCwd(workspace.getState()) === folder) {
        set({ agents });
      }
    }

    /** The form holds the stored file of this agent. */
    function edits(editor: AgentEditor | null, { name, scope }: AgentReference): boolean {
      return (
        editor !== null &&
        editor.revision !== null &&
        editor.cwd === cwd() &&
        editor.saved.name === name &&
        editor.scope === scope
      );
    }

    /** Runs an action that replaces the form; unsaved changes are dropped only if agreed. */
    function leaveEditor(action: () => Promise<void>): void {
      if (!unsavedAgent(get().editor)) {
        void action();
        return;
      }
      workspace.getState().requestConfirm({
        title: 'Закрыть без сохранения?',
        message: 'Изменения агента не сохранены и будут потеряны.',
        confirmLabel: 'Не сохранять',
        danger: true,
        onConfirm: action,
      });
    }

    /** Shows the screen, then acts on the form. */
    function openFromSidebar(action: () => Promise<void>): void {
      leaveEditor(async () => {
        set({ open: true });
        await action();
      });
    }

    async function write(editor: AgentEditor, base: string | null): Promise<void> {
      const { definition, scope } = editor;
      const { revision, problems } = await api.agent.save({
        cwd: editor.cwd,
        scope,
        definition,
        revision: base,
      });
      const current = get().editor;
      if (current?.saved === editor.saved) {
        set({
          editor: {
            ...current,
            revision,
            saved: definition,
            ...(renamedAgent(editor) ? { workflows: [] } : {}),
            ...(current.definition === definition ? { problems } : {}),
          },
        });
      }
      if (renamedAgent(editor)) {
        await api.agent.delete({ cwd: editor.cwd, name: editor.saved.name, scope });
      }
      await loadAgents();
    }

    /** The file is not the one the form is based on: lets the user choose which one stays. */
    async function askToReplace(editor: AgentEditor): Promise<void> {
      const { scope } = editor;
      const { name } = editor.definition;
      const revision = await storedRevision(editor.cwd, name, scope);
      const own = editor.revision !== null && !renamedAgent(editor);
      workspace.getState().requestConfirm({
        title: own ? 'Файл агента изменился' : 'Агент уже есть',
        message:
          revision === null
            ? `Файл ${name}.md удалили после открытия. Записать его заново?`
            : own
              ? `Файл ${name}.md правили после открытия. Сохранить поверх? Те правки пропадут.`
              : `Агент ${name} уже есть ${scope === 'project' ? 'в проекте' : 'среди глобальных'}. ` +
                'Заменить его файл?',
        confirmLabel: revision === null ? 'Записать' : 'Заменить',
        danger: true,
        onConfirm: () => attempt(() => write(editor, revision)),
        ...(own && revision !== null
          ? {
              alternative: {
                label: 'Открыть с диска',
                onChoose: () => get().editAgent({ name, scope }),
              },
            }
          : {}),
      });
    }

    async function storedRevision(
      folder: string,
      name: string,
      scope: AgentScope,
    ): Promise<string | null> {
      try {
        return (await api.agent.get({ cwd: folder, name, scope })).revision;
      } catch (error) {
        if (isHarnessFailure(error) && error.code === RpcErrorCode.AGENT_NOT_FOUND) {
          return null;
        }
        throw error;
      }
    }

    async function saveMarkdown(markdown: string, title: string, folder: string): Promise<void> {
      const name = `${title}.md`;
      await api.export.markdown({
        markdown,
        title,
        defaultPath: folder === workspace.getState().chatsDirectory ? name : `${folder}/${name}`,
      });
    }

    return {
      open: false,
      agents: [],
      editor: null,
      busy: false,
      error: null,

      async show() {
        set({ open: true });
        await get().refresh();
      },

      hide() {
        set({ open: false });
      },

      refresh: () => attempt(loadAgents),

      async loadAgents() {
        try {
          await loadAgents();
        } catch {
          // The sidebar keeps the last known agents.
        }
      },

      async createAgent() {
        await attempt(async () => {
          const definition = emptyAgent(
            freeAgentName(
              get().agents.map((agent) => agent.name),
              'agent',
            ),
          );
          await openNew(definition, definition, []);
        });
      },

      async editAgent(reference) {
        await attempt(async () => {
          const { agent, definition } = await read(reference);
          clearTimeout(validation);
          await openEditor({
            cwd: cwd(),
            scope: agent.scope,
            revision: agent.revision,
            definition,
            saved: definition,
            problems: agent.problems,
            workflows: agent.workflows,
          });
        });
      },

      async duplicateAgent(reference) {
        await attempt(async () => {
          const { agent, definition } = await read(reference);
          const name = freeAgentName(
            get().agents.map((item) => item.name),
            `${definition.name.slice(0, 59)}-copy`,
          );
          await openNew({ ...definition, name }, emptyAgent(name), agent.problems, agent.scope);
        });
      },

      openAgent(agent) {
        if (edits(get().editor, agent)) {
          // The open file keeps its unsaved changes.
          set({ open: true });
          return;
        }
        openFromSidebar(() => get().editAgent(agent));
      },

      newAgent() {
        openFromSidebar(() => get().createAgent());
      },

      copyAgent(agent) {
        openFromSidebar(() => get().duplicateAgent(agent));
      },

      async importAgent() {
        await attempt(async () => {
          const path = await api.dialog.pickAgent();
          if (path === null) {
            return;
          }
          const { definition, problems } = await api.agent.importPreview({ cwd: cwd(), path });
          await openNew(definition, emptyAgent(definition.name), problems);
        });
      },

      changeAgent(definition) {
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

      async saveAgent() {
        const editor = get().editor;
        if (editor === null) {
          return;
        }
        await attempt(async () => {
          try {
            // A renamed agent goes to a new file; the server refuses a name that is taken.
            await write(editor, renamedAgent(editor) ? null : editor.revision);
          } catch (error) {
            if (!isHarnessFailure(error) || error.code !== RpcErrorCode.AGENT_CONFLICT) {
              throw error;
            }
            await askToReplace(editor);
          }
        });
      },

      closeEditor() {
        leaveEditor(() => {
          clearTimeout(validation);
          set({ editor: null });
          return get().refresh();
        });
      },

      async requestDelete({ name, scope }) {
        await attempt(async () => {
          const folder = cwd();
          const { workflows: users } = await api.agent.get({ cwd: folder, name, scope });
          workspace.getState().requestConfirm({
            title: 'Удалить агента?',
            message:
              `Файл ${name}.md будет удалён.` +
              (users.length === 0 ? '' : ` На агента ссылаются сценарии: ${users.join(', ')}.`),
            confirmLabel: 'Удалить',
            danger: true,
            onConfirm: () =>
              attempt(async () => {
                await api.agent.delete({ cwd: folder, name, scope });
                if (edits(get().editor, { name, scope })) {
                  clearTimeout(validation);
                  set({ editor: null });
                }
                await loadAgents();
              }),
          });
        });
      },

      async exportAgent(modelInherit) {
        const editor = get().editor;
        if (editor === null || editor.revision === null) {
          return;
        }
        await attempt(async () => {
          const { name } = editor.saved;
          const { markdown } = await api.agent.export({
            cwd: editor.cwd,
            name,
            scope: editor.scope,
            modelInherit,
          });
          await saveMarkdown(markdown, name, editor.cwd);
        });
      },

      async exportDocument() {
        await attempt(async () => {
          const folder = cwd();
          const { markdown } = await api.agent.doc({ cwd: folder });
          await saveMarkdown(markdown, 'harness-agents', folder);
        });
      },

      dismiss() {
        set({ error: null });
      },
    };
  });

  store.subscribe((state, previous) => {
    if (state.open && !previous.open) {
      workflows.getState().hide();
    }
  });
  workflows.subscribe((state, previous) => {
    if (state.open && !previous.open) {
      store.getState().hide();
    }
  });
  // The model has created an agent in a chat.
  api.on('turn.toolResult', ({ name, ok }) => {
    if (ok && name === 'agent_create') {
      void store.getState().loadAgents();
    }
  });
  // Opening a session goes back to the chat; another project shows its own agents.
  workspace.subscribe((state, previous) => {
    if (state.session !== previous.session && store.getState().open) {
      store.getState().hide();
    }
    if (state.connected && !previous.connected) {
      void (store.getState().open ? store.getState().refresh() : store.getState().loadAgents());
    } else if (state.connected && contextCwd(state) !== contextCwd(previous)) {
      void store.getState().loadAgents();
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
