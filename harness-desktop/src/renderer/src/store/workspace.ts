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
import { prunePins } from '../lib/sessions';

export interface ConfirmRequest {
  title: string;
  message: string;
  confirmLabel: string;
  danger: boolean;
  onConfirm: () => Promise<void>;
}

export interface WorkspaceState {
  prefs: Prefs;
  prefsLoaded: boolean;
  /** Harness connection is initialized and session methods can be called. */
  connected: boolean;
  /** Current harness session; `null` until a project is opened. */
  session: SessionState | null;
  /** Stored sessions of the active project, newest first. */
  sessions: SessionSummary[];
  providers: ProviderSummary[];
  /** Models of the current provider, loaded when the model menu opens. */
  models: ModelSummary[];
  /** Context of the current session; `null` until known. */
  contextUsage: ContextUsage | null;
  /** A session change is in flight. */
  busy: boolean;
  error: string | null;
  paletteOpen: boolean;
  settingsOpen: boolean;
  confirm: ConfirmRequest | null;

  loadPrefs(): Promise<void>;
  onConnected(info: InitializeResult): Promise<void>;
  onDisconnected(): void;

  addProject(): Promise<void>;
  selectProject(path: string): Promise<void>;
  removeProject(path: string): Promise<void>;

  newSession(): Promise<void>;
  resumeSession(sessionId: string): Promise<void>;
  refreshSessions(): Promise<void>;
  refreshProviders(): Promise<void>;
  refreshModels(): Promise<void>;
  refreshContext(): Promise<void>;

  /** Asks to confirm, then switches the provider in a new session (`provider.switch`). */
  requestProviderSwitch(provider: Provider): void;
  switchModel(model: string): Promise<void>;
  setMode(mode: Mode): Promise<void>;
  setThinking(enabled: boolean): Promise<void>;

  togglePin(sessionId: string): void;
  renameSession(sessionId: string, title: string): void;
  requestDelete(sessionId: string): void;
  deleteSession(sessionId: string): Promise<void>;
  requestPurge(): void;

  setLayout(patch: Partial<Layout>, persist: boolean): void;
  /** Shows or hides the right panel (⌘B). */
  toggleRightPanel(): void;
  setPaletteOpen(open: boolean): void;
  setSettingsOpen(open: boolean): void;
  /** Saves a change of the settings window; main restarts the harness for a new binary. */
  updateSettings(patch: Partial<Settings>): Promise<void>;
  resolveConfirm(confirmed: boolean): Promise<void>;
  dismissError(): void;
}

export type WorkspaceStore = StoreApi<WorkspaceState>;

/** Workspace state over the harness API; `api` is `window.harness` in the app and a fake in tests. */
export function createWorkspaceStore(api: HarnessApi): WorkspaceStore {
  // Session changes run one after another, so fast clicks cannot interleave start and resume.
  let queue: Promise<unknown> = Promise.resolve();
  // The first session after the app starts takes the provider of the settings.
  let startupPending = true;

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

    async function openSession(state: SessionState): Promise<void> {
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
      if (get().prefs.activeProject !== cwd) {
        return;
      }
      set({ sessions });
      const pinned = prunePins(get().prefs.pinned, cwd, sessions);
      if (pinned.length !== get().prefs.pinned.length) {
        updatePrefs((prefs) => ({ ...prefs, pinned }));
      }
    }

    async function startIn(cwd: string): Promise<void> {
      const provider = startupPending ? startupProvider() : undefined;
      startupPending = false;
      await openSession(
        await api.session.start(provider === undefined ? { cwd } : { cwd, provider }),
      );
    }

    /** The provider of the settings, if the harness can use it. */
    function startupProvider(): Provider | undefined {
      const wanted = get().prefs.settings.startupProvider;
      const summary = get().providers.find((item) => item.provider === wanted);
      return summary?.available === true && !summary.active ? summary.provider : undefined;
    }

    return {
      prefs: defaultPrefs(),
      prefsLoaded: false,
      connected: false,
      session: null,
      sessions: [],
      providers: [],
      models: [],
      contextUsage: null,
      busy: false,
      error: null,
      paletteOpen: false,
      settingsOpen: false,
      confirm: null,

      async loadPrefs() {
        const prefs = await api.prefs.load();
        set({ prefs, prefsLoaded: true });
      },

      async onConnected(info) {
        const previous = get().session;
        set({ connected: true, providers: info.providers, session: null });
        const cwd = get().prefs.activeProject;
        if (cwd === null) {
          return;
        }
        await serial(async () => {
          // After a restart, continue the session that was open if it was already stored.
          if (previous?.sessionId != null && previous.cwd === cwd) {
            try {
              await openSession(await api.session.resume({ cwd, reference: previous.sessionId }));
              return;
            } catch (error) {
              if (!isHarnessFailure(error) || error.code !== RpcErrorCode.SESSION_NOT_FOUND) {
                throw error;
              }
            }
          }
          await startIn(cwd);
        });
      },

      onDisconnected() {
        set({ connected: false, contextUsage: null });
      },

      async addProject() {
        const path = await api.dialog.pickDirectory();
        if (path === null) {
          return;
        }
        if (!get().prefs.projects.some((project) => project.path === path)) {
          updatePrefs((prefs) => ({
            ...prefs,
            projects: [...prefs.projects, { path, name: projectName(path) }],
          }));
        }
        await get().selectProject(path);
      },

      async selectProject(path) {
        if (get().prefs.activeProject !== path) {
          updatePrefs((prefs) => ({ ...prefs, activeProject: path }));
          set({ sessions: [] });
        }
        if (!get().connected) {
          return;
        }
        await serial(() => startIn(path));
      },

      async removeProject(path) {
        const wasActive = get().prefs.activeProject === path;
        updatePrefs((prefs) => {
          const projects = prefs.projects.filter((project) => project.path !== path);
          return {
            ...prefs,
            projects,
            activeProject: wasActive ? (projects[0]?.path ?? null) : prefs.activeProject,
            pinned: prefs.pinned.filter((pin) => pin.cwd !== path),
          };
        });
        if (!wasActive) {
          return;
        }
        set({ sessions: [], session: null });
        const next = get().prefs.activeProject;
        if (next !== null) {
          await get().selectProject(next);
        }
      },

      async newSession() {
        const cwd = get().prefs.activeProject;
        if (cwd === null) {
          await get().addProject();
          return;
        }
        if (!get().connected) {
          return;
        }
        await serial(() => startIn(cwd));
      },

      async resumeSession(sessionId) {
        const cwd = get().prefs.activeProject;
        if (cwd === null || !get().connected || get().session?.sessionId === sessionId) {
          return;
        }
        await serial(async () => {
          startupPending = false;
          await openSession(await api.session.resume({ cwd, reference: sessionId }));
        });
      },

      async refreshSessions() {
        const cwd = get().prefs.activeProject;
        if (cwd === null || !get().connected) {
          return;
        }
        try {
          await loadSessions(cwd);
        } catch (error) {
          set({ error: describe(error) });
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

      requestProviderSwitch(provider) {
        const session = get().session;
        if (session === null || session.provider === provider) {
          return;
        }
        set({
          confirm: {
            title: `Переключиться на ${provider}?`,
            message:
              'Смена провайдера начинает новую сессию с его моделью по умолчанию. Текущая сессия сохранится в «Недавних».',
            confirmLabel: 'Переключить',
            danger: false,
            onConfirm: async () => {
              if (!get().connected) {
                return;
              }
              await serial(async () => {
                set({ models: [] });
                await openSession(await api.provider.switch({ provider }));
              });
            },
          },
        });
      },

      async switchModel(model) {
        if (get().session?.model === model) {
          return;
        }
        await changeSession(() => api.model.switch({ model }));
      },

      async setMode(mode) {
        if (get().session?.mode === mode) {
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

      togglePin(sessionId) {
        const cwd = get().prefs.activeProject;
        if (cwd === null) {
          return;
        }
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

      requestDelete(sessionId) {
        const summary = get().sessions.find((session) => session.sessionId === sessionId);
        const title = get().prefs.titles[sessionId] ?? summary?.title ?? 'сессию';
        set({
          confirm: {
            title: 'Удалить сессию?',
            message: `«${title}» и её история будут удалены с диска. Это нельзя отменить.`,
            confirmLabel: 'Удалить',
            danger: true,
            onConfirm: () => get().deleteSession(sessionId),
          },
        });
      },

      async deleteSession(sessionId) {
        const cwd = get().prefs.activeProject;
        if (cwd === null || !get().connected) {
          return;
        }
        await serial(async () => {
          // The harness refuses to delete the session in use: move to a new one first.
          if (get().session?.sessionId === sessionId) {
            set({ session: await api.session.start({ cwd }) });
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
        const cwd = get().prefs.activeProject;
        if (cwd === null) {
          return;
        }
        set({
          confirm: {
            title: 'Удалить сессии проекта?',
            message: `Все сохранённые сессии ${projectName(cwd)}, кроме текущей, будут удалены с диска.`,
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
        get().setLayout({ rightVisible: !get().prefs.layout.rightVisible }, true);
      },

      setPaletteOpen(open) {
        set({ paletteOpen: open });
      },

      setSettingsOpen(open) {
        set({ settingsOpen: open });
      },

      updateSettings(patch) {
        return changePrefs(
          (prefs) => ({ ...prefs, settings: { ...prefs.settings, ...patch } }),
          true,
        );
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

function withoutKey(record: Readonly<Record<string, string>>, key: string): Record<string, string> {
  return Object.fromEntries(Object.entries(record).filter(([name]) => name !== key));
}

function describe(error: unknown): string {
  if (isHarnessFailure(error)) {
    return error.message;
  }
  return error instanceof Error ? error.message : String(error);
}
