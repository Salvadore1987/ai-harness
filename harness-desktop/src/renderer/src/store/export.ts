import { createStore, type StoreApi } from 'zustand/vanilla';
import { isHarnessFailure, type HarnessApi } from '@shared/api';
import { exportFileName, type ExportFormat } from '@shared/export';
import type { WorkspaceState, WorkspaceStore } from './workspace';

/** The stored session to export. */
export interface ExportTarget {
  sessionId: string;
  cwd: string;
  title: string;
}

export interface ExportOptions {
  format: ExportFormat;
  /** Reasoning of the answers. */
  thinking: boolean;
  /** Tool calls as a folded list. */
  tools: boolean;
  /** Work of the agents under their calls: nothing without `tools`. */
  agents: boolean;
}

/**
 * Defaults of `session.export`: tool calls in, reasoning out. Memory is never part of a session
 * export: it has its own export to Markdown in the settings.
 */
export const DEFAULT_EXPORT_OPTIONS: ExportOptions = {
  format: 'markdown',
  thinking: false,
  tools: true,
  agents: false,
};

export interface ExportState {
  /** Session of the open export dialog; `null` when the dialog is closed. */
  target: ExportTarget | null;
  /** Options of the dialog; kept between exports while the app runs. */
  options: ExportOptions;
  busy: boolean;
  error: string | null;

  /** Opens the dialog for a stored session (the `…` menu of the sidebar). */
  open(target: ExportTarget): void;
  /**
   * Opens the dialog for the open session (header, palette, ⌘⇧E, `/export`).
   *
   * @returns `false` when the session has no stored turn yet
   */
  openCurrent(): boolean;
  close(): void;
  setOptions(patch: Partial<ExportOptions>): void;
  /**
   * Builds the document in the harness, asks where to save and writes it; closes the dialog once
   * the file is written and keeps it open when the save dialog is cancelled or the export fails.
   */
  run(): Promise<void>;
}

export type ExportStore = StoreApi<ExportState>;

/** Title of a session as the sidebar shows it: local rename, stored title, harness title. */
export function sessionTitle(
  state: Pick<WorkspaceState, 'prefs' | 'sessionsByCwd' | 'session'>,
  sessionId: string,
  cwd: string,
): string {
  return (
    state.prefs.titles[sessionId] ??
    state.sessionsByCwd[cwd]?.find((item) => item.sessionId === sessionId)?.title ??
    (state.session?.sessionId === sessionId ? state.session.title : null) ??
    'Сессия'
  );
}

/** Folder and suggested name of the file: the project of the session, or only the name. */
export function exportDefaultPath(
  target: ExportTarget,
  format: ExportFormat,
  chatsDirectory: string | null,
): string {
  const name = exportFileName(target.title, format);
  return target.cwd === chatsDirectory ? name : `${target.cwd.replace(/\/+$/, '')}/${name}`;
}

export function createExportStore(api: HarnessApi, workspace: WorkspaceStore): ExportStore {
  return createStore<ExportState>()((set, get) => ({
    target: null,
    options: DEFAULT_EXPORT_OPTIONS,
    busy: false,
    error: null,

    open(target) {
      set({ target, busy: false, error: null });
    },

    openCurrent() {
      const state = workspace.getState();
      const sessionId = state.session?.sessionId ?? null;
      if (state.session === null || sessionId === null) {
        return false;
      }
      const cwd = state.session.cwd;
      get().open({ sessionId, cwd, title: sessionTitle(state, sessionId, cwd) });
      return true;
    },

    close() {
      if (!get().busy) {
        set({ target: null, error: null });
      }
    },

    setOptions(patch) {
      set({ options: { ...get().options, ...patch } });
    },

    async run() {
      const { target, options, busy } = get();
      if (target === null || busy) {
        return;
      }
      set({ busy: true, error: null });
      try {
        const { markdown } = await api.session.export({
          sessionId: target.sessionId,
          includeThinking: options.thinking,
          includeTools: options.tools,
          includeMemory: false,
          includeAgents: options.agents,
        });
        const request = {
          markdown,
          title: target.title,
          defaultPath: exportDefaultPath(
            target,
            options.format,
            workspace.getState().chatsDirectory,
          ),
        };
        const path =
          options.format === 'markdown'
            ? await api.export.markdown(request)
            : await api.export.pdf(request);
        set(path === null ? { busy: false } : { busy: false, target: null });
      } catch (error) {
        set({ busy: false, error: describe(error) });
      }
    },
  }));
}

function describe(error: unknown): string {
  if (isHarnessFailure(error)) {
    return error.message;
  }
  return error instanceof Error ? error.message : String(error);
}
