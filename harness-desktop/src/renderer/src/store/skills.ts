import { createStore, type StoreApi } from 'zustand/vanilla';
import { isHarnessFailure, type HarnessApi } from '@shared/api';
import type { SkillSummary } from '@shared/protocol';
import type { WorkspaceStore } from './workspace';

export interface SkillsState {
  /** Skills the current session sees: the global ones and, in a project, its own. */
  skills: SkillSummary[];
  /** Folder the skills were listed for; `null` before the first list. */
  cwd: string | null;
  error: string | null;

  /** Lists the skills of the current session again: the harness scans the folders each time. */
  refresh(): Promise<void>;
}

export type SkillsStore = StoreApi<SkillsState>;

/**
 * Skills of the current session for the `/` completion, the palette and the settings. The list
 * follows the session folder and the connection; a skill added on disk shows up on `refresh`.
 */
export function createSkillsStore(api: HarnessApi, workspace: WorkspaceStore): SkillsStore {
  const store = createStore<SkillsState>()((set) => ({
    skills: [],
    cwd: null,
    error: null,

    async refresh() {
      const { session, connected } = workspace.getState();
      if (session === null || !connected) {
        set({ skills: [], cwd: null, error: null });
        return;
      }
      const cwd = session.cwd;
      try {
        const { skills } = await api.skills.list({ cwd });
        if (workspace.getState().session?.cwd === cwd) {
          set({ skills, cwd, error: null });
        }
      } catch (error) {
        if (workspace.getState().session?.cwd === cwd) {
          set({ skills: [], cwd, error: describe(error) });
        }
      }
    },
  }));

  workspace.subscribe((state, previous) => {
    const folderChanged = state.session?.cwd !== previous.session?.cwd;
    const reconnected = state.connected && !previous.connected;
    if (folderChanged || reconnected) {
      void store.getState().refresh();
    }
  });
  if (workspace.getState().session !== null) {
    void store.getState().refresh();
  }
  return store;
}

function describe(error: unknown): string {
  if (isHarnessFailure(error)) {
    return error.message;
  }
  return error instanceof Error ? error.message : String(error);
}
