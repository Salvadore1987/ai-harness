import { createStore, type StoreApi } from 'zustand/vanilla';
import { isHarnessFailure, type HarnessApi } from '@shared/api';
import {
  LEFT_WIDTH,
  RIGHT_WIDTH,
  clampWidth,
  defaultPrefs,
  projectName,
  type Layout,
  type Prefs,
  type Settings,
} from '@shared/prefs';
import {
  RpcErrorCode,
  type ContextUsage,
  type InitializeResult,
  type Mode,
  type ModelSummary,
  type Provider,
  type SessionState,
  type SessionSummary,
  type ProviderSummary,
} from '@shared/protocol';
import { shortModelName } from '../lib/models';
import { listedDirectories, prunePins } from '../lib/sessions';

export interface ConfirmRequest {
  title: string;
  message: string;
  confirmLabel: string;
  danger: boolean;
  onConfirm: () => Promise<void>;
  /** A second way to go on, besides the confirm and the cancel. */
  alternative?: { label: string; onChoose: () => Promise<void> };
}

export interface WorkspaceState {
  prefs: Prefs;
  prefsLoaded: boolean;
  /**
   * Folder of the chats, `<HARNESS_HOME>/chats`: the `cwd` of sessions without a project; `null`
   * until known or when main could not tell it.
   */
  chatsDirectory: string | null;
  /** Harness connection is initialized and session methods can be called. */
  connected: boolean;
  /** Current harness session; `null` until one starts. */
  session: SessionState | null;
  /**
   * Stored sessions by folder, newest first: the chats, the current context, the expanded projects
   * and the projects with pins (`listedDirectories`).
   */
  sessionsByCwd: Record<string, SessionSummary[]>;
  providers: ProviderSummary[];
  /** Models of the current provider, loaded when the model menu opens. */
  models: ModelSummary[];
  /** Context of the current session; `null` until known. */
  contextUsage: ContextUsage | null;
  /**
   * Session the user opened with «Новый чат», ⌘N or «Новая сессия»: only it shows as a draft row
   * in the sidebar, not the one opened at startup.
   */
  requestedDraft: string | null;
  /** A session change is in flight. */
  busy: boolean;
  error: string | null;
  paletteOpen: boolean;
  /** The window is too narrow for three columns: the right panel lies over the chat. */
  narrow: boolean;
  /** The right panel of a narrow window is open; it starts closed and is not remembered. */
  overlayOpen: boolean;
  settingsOpen: boolean;
  /** Section the settings window opens on. */
  settingsTab: SettingsTab;
  confirm: ConfirmRequest | null;

  loadPrefs(): Promise<void>;
  /** Marks the harness ready: reopens the session of a restarted harness, else the welcome stays. */
  onConnected(info: InitializeResult): Promise<void>;
  onDisconnected(): void;

  /** Asks for a folder, adds it as a project and starts a session there. */
  addProject(): Promise<void>;
  /**
   * Asks for a folder, a new one or an existing one, and adds it as a project without opening a
   * session there.
   *
   * @returns the folder, or `null` when the user cancels
   */
  pickProject(): Promise<string | null>;
  /** Forgets the project; its open session gives way to a new chat. */
  removeProject(path: string): Promise<void>;
  /** Opens or closes the project's list of sessions in the sidebar. */
  toggleProject(path: string): Promise<void>;
  /** Hides or shows the list of workflows under the Workflows button of the sidebar. */
  toggleWorkflows(): void;
  /** The same for the list of agents under the Agents button. */
  toggleAgents(): void;

  /** Starts a chat: a session in the chats folder, always in `chat` mode (⌘N). */
  newChat(): Promise<void>;
  /** Starts a session of the project, in `manual` mode when the model can call tools. */
  newProjectSession(path: string): Promise<void>;
  /** Starts a session in the current context: a chat or the active project (`/clear`). */
  newSession(): Promise<void>;
  /** Continues a stored session; its folder becomes the context. */
  resumeSession(sessionId: string, cwd: string): Promise<void>;
  /** Reloads the sessions of every listed folder. */
  refreshSessions(): Promise<void>;
  refreshProviders(): Promise<void>;
  refreshModels(): Promise<void>;
  refreshContext(): Promise<void>;

  /**
   * Asks to confirm, then switches the provider in a new session (`provider.switch`), with its
   * default model or the given one.
   */
  requestProviderSwitch(provider: Provider, model?: string): void;
  /** Shows the confirmation dialog for an action of another store. */
  requestConfirm(request: ConfirmRequest): void;
  switchModel(model: string): Promise<void>;
  setMode(mode: Mode): Promise<void>;
  setThinking(enabled: boolean): Promise<void>;
  /** Switches the memory of the open session (`memory.toggle`), stored in its JSONL. */
  setMemory(enabled: boolean): Promise<void>;
  /** Global switch of the settings: whether new sessions see the memory. */
  setMemoryDefault(enabled: boolean): Promise<void>;
  /** The same two switches for the knowledge base (`knowledge.toggle`). */
  setKnowledge(enabled: boolean): Promise<void>;
  setKnowledgeDefault(enabled: boolean): Promise<void>;
  /** Switches the agent autostart of the open session (`agent.autostart.toggle`). */
  setAgentAutostart(enabled: boolean): Promise<void>;

  togglePin(sessionId: string, cwd: string): void;
  renameSession(sessionId: string, title: string): void;
  requestDelete(sessionId: string, cwd: string): void;
  deleteSession(sessionId: string, cwd: string): Promise<void>;
  /** Asks to confirm, then deletes the stored sessions of the context except the open one. */
  requestPurge(): void;

  setLayout(patch: Partial<Layout>, persist: boolean): void;
  /** Shows or hides the right panel (⌘B). */
  toggleRightPanel(): void;
  setNarrow(narrow: boolean): void;
  /** Hides or shows the sidebar (⌘\). */
  toggleLeftPanel(): void;
  setPaletteOpen(open: boolean): void;
  /** Opens the settings (on `tab`, the general section by default) or closes them. */
  setSettingsOpen(open: boolean, tab?: SettingsTab): void;
  /** Saves a change of the settings window; main restarts the harness for a new binary. */
  updateSettings(patch: Partial<Settings>): Promise<void>;
  /** Names of the models of a provider, for the default model of the settings. */
  providerModels(provider: Provider): Promise<string[]>;
  resolveConfirm(confirmed: boolean): Promise<void>;
  dismissError(): void;
}

export type WorkspaceStore = StoreApi<WorkspaceState>;

export type SettingsTab = 'general' | 'providers' | 'memory' | 'knowledge' | 'skills';

/** Whether the right panel is shown, as a column or over the chat. */
export function rightPanelShown(state: WorkspaceState): boolean {
  return state.narrow ? state.overlayOpen : state.prefs.layout.rightVisible;
}

type ContextState = Pick<WorkspaceState, 'prefs' | 'chatsDirectory'>;

/** Name of a provider for people: its display name, or the id when it is not known. */
export function providerName(providers: readonly ProviderSummary[], provider: Provider): string {
  return providers.find((item) => item.provider === provider)?.displayName ?? provider;
}

/** Folder of new sessions: the active project, or the chats folder without one. */
export function contextCwd(state: ContextState): string | null {
  return state.prefs.activeProject ?? state.chatsDirectory;
}

/** The current context is the chats, not a project. */
export function isChatContext(state: ContextState): boolean {
  return state.prefs.activeProject === null;
}

/**
 * The open session is a chat: it lives in the chats folder. A chat stays in `chat` mode, without
 * tools, `@` files or the outputs panel.
 */
export function isChatSession(state: Pick<WorkspaceState, 'session' | 'chatsDirectory'>): boolean {
  return state.session !== null && state.session.cwd === state.chatsDirectory;
}

/** Stored sessions of the current context, newest first. */
export function contextSessions(
  state: ContextState & Pick<WorkspaceState, 'sessionsByCwd'>,
): SessionSummary[] {
  const cwd = contextCwd(state);
  return cwd === null ? [] : (state.sessionsByCwd[cwd] ?? []);
}

const NO_CHATS = 'Папка чатов недоступна: перезапустите приложение';

/** Workspace state over the harness API; `api` is `window.harness` in the app and a fake in tests. */
export function createWorkspaceStore(api: HarnessApi): WorkspaceStore {
  // Session changes run one after another, so fast clicks cannot interleave start and resume.
  let queue: Promise<unknown> = Promise.resolve();
  // The first session after the app starts takes the provider of the settings.

  return createStore<WorkspaceState>()((set, get) => {
    function serial<T>(task: () => Promise<T>): Promise<T | undefined> {
      const run = async (): Promise<T | undefined> => {
        set({ busy: true });
        try {
          return await task();
        } catch (error) {
          set({ error: describe(error) });
          return undefined;
        } finally {
          set({ busy: false });
        }
      };
      const next = queue.then(run, run);
      queue = next;
      return next;
    }

    function updatePrefs(change: (prefs: Prefs) => Prefs, persist = true): void {
      void changePrefs(change, persist);
    }

    /** Like `updatePrefs`, for callers that wait until the settings are on disk. */
    function changePrefs(change: (prefs: Prefs) => Prefs, persist: boolean): Promise<void> {
      const prefs = change(get().prefs);
      set({ prefs });
      if (!persist) {
        return Promise.resolve();
      }
      return api.prefs.save(prefs).catch((error: unknown) => set({ error: describe(error) }));
    }

    /** Makes the folder the context of new sessions; a project is expanded in the sidebar. */
    function setContext(cwd: string): void {
      const project = cwd === get().chatsDirectory ? null : cwd;
      const { activeProject, expandedProjects } = get().prefs;
      const expand = project !== null && !expandedProjects.includes(project);
      if (activeProject === project && !expand) {
        return;
      }
      updatePrefs((prefs) => ({
        ...prefs,
        activeProject: project,
        expandedProjects: expand ? [...prefs.expandedProjects, project] : prefs.expandedProjects,
      }));
    }

    async function openSession(state: SessionState): Promise<void> {
      setContext(state.cwd);
      set({ session: state, contextUsage: null });
      await Promise.all([
        loadSessions(state.cwd),
        get().refreshProviders(),
        get().refreshContext(),
      ]);
    }

    /** Runs a change of the current session; the harness answers with its new state. */
    async function changeSession(change: () => Promise<SessionState>): Promise<void> {
      if (get().session === null || !get().connected) {
        return;
      }
      await serial(async () => {
        set({ session: await change() });
        await get().refreshContext();
      });
    }

    async function loadSessions(cwd: string): Promise<void> {
      const { sessions } = await api.session.list({ cwd });
      if (!listedDirectories(get().prefs, get().chatsDirectory).includes(cwd)) {
        return;
      }
      set({ sessionsByCwd: { ...get().sessionsByCwd, [cwd]: sessions } });
      const pinned = prunePins(get().prefs.pinned, cwd, sessions);
      if (pinned.length !== get().prefs.pinned.length) {
        updatePrefs((prefs) => ({ ...prefs, pinned }));
      }
    }

    /**
     * Starts a session in the folder without opening it. The harness chooses the mode: `chat` in
     * the chats folder and for a model without tools, `manual` in a project.
     */
    async function startSession(cwd: string): Promise<SessionState> {
      const { memoryEnabled: memory, knowledgeEnabled: knowledge, settings } = get().prefs;
      const switches = { cwd, memory, knowledge, agentAutostart: settings.agentAutostart };
      const provider = defaultProvider();
      if (provider === undefined) {
        return api.session.start(switches);
      }
      const model = settings.defaultModel;
      if (model === null) {
        return api.session.start({ ...switches, provider });
      }
      // A model gone from the provider must not keep new sessions from starting.
      return api.session
        .start({ ...switches, provider, model })
        .catch(() => api.session.start({ ...switches, provider }));
    }

    /** The harness forgets the limit with its process: the settings of the app keep it. */
    async function sendAgentParallel(): Promise<void> {
      try {
        await api.agent.parallel({ maxParallel: get().prefs.settings.agentParallel });
      } catch (error) {
        set({ error: describe(error) });
      }
    }

    async function startIn(cwd: string): Promise<void> {
      await openSession(await startSession(cwd));
    }

    /** Continues a stored session in the default mode of its folder. */
    async function resumeIn(cwd: string, sessionId: string): Promise<void> {
      await openSession(await api.session.resume({ cwd, reference: sessionId }));
    }

    /** The provider of the settings, if the harness can use it. */
    function defaultProvider(): Provider | undefined {
      const wanted = get().prefs.settings.startupProvider;
      const summary = get().providers.find((item) => item.provider === wanted);
      return summary?.available === true ? summary.provider : undefined;
    }

    return {
      prefs: defaultPrefs(),
      prefsLoaded: false,
      chatsDirectory: null,
      connected: false,
      session: null,
      sessionsByCwd: {},
      providers: [],
      models: [],
      requestedDraft: null,
      contextUsage: null,
      busy: false,
      error: null,
      paletteOpen: false,
      narrow: false,
      overlayOpen: false,
      settingsOpen: false,
      settingsTab: 'general',
      confirm: null,

      async loadPrefs() {
        const [prefs, chatsDirectory] = await Promise.all([
          api.prefs.load(),
          api.chatsDirectory().catch(() => null),
        ]);
        set({ prefs, chatsDirectory, prefsLoaded: true });
      },

      async onConnected(info) {
        const previous = get().session;
        set({ connected: true, providers: info.providers, session: null });
        void sendAgentParallel();
        const cwd = contextCwd(get());
        if (cwd === null) {
          set({ error: NO_CHATS });
          return;
        }
        // The app starts on the welcome screen; only a restarted harness reopens a session.
        if (previous === null) {
          await get().refreshSessions();
          return;
        }
        await serial(async () => {
          // After a restart, continue the session that was open if it was already stored.
          if (previous.sessionId != null && previous.cwd === cwd) {
            try {
              await resumeIn(cwd, previous.sessionId);
              return;
            } catch (error) {
              if (!isHarnessFailure(error) || error.code !== RpcErrorCode.SESSION_NOT_FOUND) {
                throw error;
              }
            }
          }
          await startIn(cwd);
        });
        await get().refreshSessions();
      },

      onDisconnected() {
        set({ connected: false, contextUsage: null });
      },

      async addProject() {
        const path = await get().pickProject();
        if (path !== null) {
          await get().newProjectSession(path);
        }
      },

      async pickProject() {
        const path = await api.dialog.pickDirectory();
        if (path !== null && !get().prefs.projects.some((project) => project.path === path)) {
          updatePrefs((prefs) => ({
            ...prefs,
            projects: [...prefs.projects, { path, name: projectName(path) }],
          }));
        }
        return path;
      },

      async removeProject(path) {
        const wasActive = get().prefs.activeProject === path;
        updatePrefs((prefs) => ({
          ...prefs,
          projects: prefs.projects.filter((project) => project.path !== path),
          activeProject: wasActive ? null : prefs.activeProject,
          expandedProjects: prefs.expandedProjects.filter((item) => item !== path),
          pinned: prefs.pinned.filter((pin) => pin.cwd !== path),
        }));
        set({ sessionsByCwd: withoutKey(get().sessionsByCwd, path) });
        if (!wasActive) {
          return;
        }
        set({ session: null, contextUsage: null });
        await get().newChat();
      },

      toggleWorkflows() {
        updatePrefs((prefs) => ({ ...prefs, workflowsCollapsed: !prefs.workflowsCollapsed }));
      },

      toggleAgents() {
        updatePrefs((prefs) => ({ ...prefs, agentsCollapsed: !prefs.agentsCollapsed }));
      },

      async toggleProject(path) {
        const expanded = get().prefs.expandedProjects.includes(path);
        updatePrefs((prefs) => ({
          ...prefs,
          expandedProjects: expanded
            ? prefs.expandedProjects.filter((item) => item !== path)
            : [...prefs.expandedProjects, path],
        }));
        if (expanded || !get().connected) {
          return;
        }
        try {
          await loadSessions(path);
        } catch (error) {
          set({ error: describe(error) });
        }
      },

      async newChat() {
        const chats = get().chatsDirectory;
        if (chats === null) {
          set({ error: NO_CHATS });
          return;
        }
        setContext(chats);
        if (!get().connected) {
          return;
        }
        await serial(() => startIn(chats));
        set({ requestedDraft: get().session?.sessionId ?? null });
      },

      async newProjectSession(path) {
        setContext(path);
        if (!get().connected) {
          return;
        }
        await serial(() => startIn(path));
        set({ requestedDraft: get().session?.sessionId ?? null });
      },

      async newSession() {
        const project = get().prefs.activeProject;
        await (project === null ? get().newChat() : get().newProjectSession(project));
      },

      async resumeSession(sessionId, cwd) {
        const current = get().session;
        if (!get().connected || (current?.sessionId === sessionId && current.cwd === cwd)) {
          return;
        }
        await serial(() => resumeIn(cwd, sessionId));
      },

      async refreshSessions() {
        if (!get().connected) {
          return;
        }
        const folders = listedDirectories(get().prefs, get().chatsDirectory);
        const results = await Promise.allSettled(folders.map((cwd) => loadSessions(cwd)));
        const failed = results.find((result) => result.status === 'rejected');
        if (failed !== undefined) {
          set({ error: describe(failed.reason) });
        }
      },

      async refreshProviders() {
        if (!get().connected) {
          return;
        }
        try {
          const { providers } = await api.provider.list();
          set({ providers });
        } catch {
          // The indicator keeps the last known state.
        }
      },

      async refreshModels() {
        if (!get().connected) {
          return;
        }
        try {
          const { models } = await api.model.list({});
          set({ models });
        } catch (error) {
          set({ error: describe(error) });
        }
      },

      async refreshContext() {
        if (get().session === null || !get().connected) {
          return;
        }
        const sessionId = get().session?.sessionId;
        try {
          const usage = await api.context.usage();
          if (get().session?.sessionId === sessionId) {
            set({ contextUsage: usage });
          }
        } catch {
          // The ring keeps the last known value.
        }
      },

      requestProviderSwitch(provider, model) {
        const session = get().session;
        if (session === null || session.provider === provider) {
          return;
        }
        set({
          confirm: {
            title: `Переключиться на ${providerName(get().providers, provider)}?`,
            message: `Смена провайдера начинает новую сессию с ${
              model === undefined ? 'его моделью по умолчанию' : `моделью ${shortModelName(model)}`
            }. Текущая сессия сохранится в списке.`,
            confirmLabel: 'Переключить',
            danger: false,
            onConfirm: async () => {
              if (!get().connected) {
                return;
              }
              await serial(async () => {
                set({ models: [] });
                const next = await api.provider.switch({ provider });
                await openSession(next);
                if (model !== undefined && next.model !== model) {
                  set({ session: await api.model.switch({ model }) });
                  await get().refreshContext();
                }
              });
            },
          },
        });
      },

      requestConfirm(request) {
        set({ confirm: request });
      },

      async switchModel(model) {
        if (get().session?.model === model) {
          return;
        }
        await changeSession(() => api.model.switch({ model }));
      },

      async setMode(mode) {
        // A chat never calls tools: the other modes belong to project sessions.
        if (get().session?.mode === mode || (mode !== 'chat' && isChatSession(get()))) {
          return;
        }
        await changeSession(() => api.mode.set({ mode }));
      },

      async setThinking(enabled) {
        await changeSession(async () => {
          const result = await api.thinking.toggle({ enabled });
          const session = get().session;
          if (session === null) {
            throw new Error('Нет активной сессии');
          }
          return { ...session, thinkingEnabled: result.enabled };
        });
      },

      async setMemory(enabled) {
        await changeSession(async () => {
          const result = await api.memory.toggle({ enabled });
          const session = get().session;
          if (session === null) {
            throw new Error('Нет активной сессии');
          }
          return { ...session, memoryEnabled: result.enabled };
        });
      },

      setMemoryDefault(enabled) {
        return changePrefs((prefs) => ({ ...prefs, memoryEnabled: enabled }), true);
      },

      async setKnowledge(enabled) {
        await changeSession(async () => {
          const result = await api.knowledge.toggle({ enabled });
          const session = get().session;
          if (session === null) {
            throw new Error('Нет активной сессии');
          }
          return { ...session, knowledgeEnabled: result.enabled };
        });
      },

      setKnowledgeDefault(enabled) {
        return changePrefs((prefs) => ({ ...prefs, knowledgeEnabled: enabled }), true);
      },

      async setAgentAutostart(enabled) {
        await changeSession(async () => {
          const result = await api.agent.autostart({ enabled });
          const session = get().session;
          if (session === null) {
            throw new Error('Нет активной сессии');
          }
          return { ...session, agentAutostart: result.enabled };
        });
      },

      togglePin(sessionId, cwd) {
        updatePrefs((prefs) => ({
          ...prefs,
          pinned: prefs.pinned.some((pin) => pin.sessionId === sessionId)
            ? prefs.pinned.filter((pin) => pin.sessionId !== sessionId)
            : [...prefs.pinned, { sessionId, cwd }],
        }));
      },

      renameSession(sessionId, title) {
        const trimmed = title.trim();
        updatePrefs((prefs) => {
          const titles = withoutKey(prefs.titles, sessionId);
          return {
            ...prefs,
            titles: trimmed === '' ? titles : { ...titles, [sessionId]: trimmed },
          };
        });
      },

      requestDelete(sessionId, cwd) {
        const summary = get().sessionsByCwd[cwd]?.find((item) => item.sessionId === sessionId);
        const title = get().prefs.titles[sessionId] ?? summary?.title ?? 'сессию';
        set({
          confirm: {
            title: 'Удалить сессию?',
            message: `«${title}» и её история будут удалены с диска. Это нельзя отменить.`,
            confirmLabel: 'Удалить',
            danger: true,
            onConfirm: () => get().deleteSession(sessionId, cwd),
          },
        });
      },

      async deleteSession(sessionId, cwd) {
        if (!get().connected) {
          return;
        }
        await serial(async () => {
          // The harness refuses to delete the session in use: move to a new one first.
          const current = get().session;
          if (current?.sessionId === sessionId) {
            set({ session: await startSession(current.cwd), contextUsage: null });
          }
          await api.session.delete({ sessionId });
          updatePrefs((prefs) => {
            return {
              ...prefs,
              titles: withoutKey(prefs.titles, sessionId),
              pinned: prefs.pinned.filter((pin) => pin.sessionId !== sessionId),
            };
          });
          await loadSessions(cwd);
        });
      },

      requestPurge() {
        const cwd = contextCwd(get());
        if (cwd === null) {
          return;
        }
        const chats = isChatContext(get());
        set({
          confirm: {
            title: chats ? 'Удалить старые чаты?' : 'Удалить сессии проекта?',
            message: chats
              ? 'Все сохранённые чаты, кроме текущего, будут удалены с диска.'
              : `Все сохранённые сессии ${projectName(cwd)}, кроме текущей, будут удалены с диска.`,
            confirmLabel: 'Удалить',
            danger: true,
            onConfirm: async () => {
              await serial(async () => {
                await api.session.purge({ cwd });
                await loadSessions(cwd);
              });
            },
          },
        });
      },

      setLayout(patch, persist) {
        updatePrefs((prefs) => {
          const layout = { ...prefs.layout, ...patch };
          return {
            ...prefs,
            layout: {
              ...layout,
              leftWidth: clampWidth(layout.leftWidth, LEFT_WIDTH),
              rightWidth: clampWidth(layout.rightWidth, RIGHT_WIDTH),
            },
          };
        }, persist);
      },

      toggleRightPanel() {
        if (get().narrow) {
          set({ overlayOpen: !get().overlayOpen });
        } else {
          get().setLayout({ rightVisible: !get().prefs.layout.rightVisible }, true);
        }
      },

      setNarrow(narrow) {
        set({ narrow, overlayOpen: false });
      },

      toggleLeftPanel() {
        get().setLayout({ leftVisible: !get().prefs.layout.leftVisible }, true);
      },

      setPaletteOpen(open) {
        set({ paletteOpen: open });
      },

      setSettingsOpen(open, tab = 'general') {
        set(open ? { settingsOpen: true, settingsTab: tab } : { settingsOpen: false });
      },

      async providerModels(provider) {
        const { models } = await api.model.list({ provider });
        return models.map((model) => model.name);
      },

      async updateSettings(patch) {
        await changePrefs(
          (prefs) => ({ ...prefs, settings: { ...prefs.settings, ...patch } }),
          true,
        );
        // Without a connection the next one sends it.
        if (patch.agentParallel !== undefined && get().connected) {
          await sendAgentParallel();
        }
      },

      async resolveConfirm(confirmed) {
        const request = get().confirm;
        set({ confirm: null });
        if (confirmed && request !== null) {
          await request.onConfirm();
        }
      },

      dismissError() {
        set({ error: null });
      },
    };
  });
}

function withoutKey<T>(record: Readonly<Record<string, T>>, key: string): Record<string, T> {
  return Object.fromEntries(Object.entries(record).filter(([name]) => name !== key));
}

function describe(error: unknown): string {
  if (isHarnessFailure(error)) {
    return error.message;
  }
  return error instanceof Error ? error.message : String(error);
}
