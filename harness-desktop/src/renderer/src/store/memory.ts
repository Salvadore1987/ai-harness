import { createStore, type StoreApi } from 'zustand/vanilla';
import { isHarnessFailure, type HarnessApi } from '@shared/api';
import { exportFileName } from '@shared/export';
import { projectName, type Project } from '@shared/prefs';
import type { MemoryEntry } from '@shared/protocol';
import type { WorkspaceStore } from './workspace';

/** Entries of one scope in the settings: global or of a project, shared or of one agent. */
export interface MemoryGroup {
  /** Project folder; `null` for the global entries. */
  project: string | null;
  /** Agent whose own memory it is; `null` for the shared one. */
  agent: string | null;
  label: string;
  entries: MemoryEntry[];
}

/**
 * Groups the whole memory for the settings: «Общая» first (also when empty, it takes new
 * entries), then the projects in the order the harness lists them, named as in the sidebar, and
 * after them a group for each agent with a memory of its own.
 */
export function memoryGroups(
  entries: readonly MemoryEntry[],
  projects: readonly Project[],
): MemoryGroup[] {
  const groups: MemoryGroup[] = [{ project: null, agent: null, label: 'Общая', entries: [] }];
  const own = entries.filter((entry) => entry.agent !== undefined);
  for (const entry of [...entries.filter((item) => item.agent === undefined), ...own]) {
    const agent = entry.agent ?? null;
    const project = entry.scope === 'project' ? entry.project : null;
    let group = groups.find((item) => item.project === project && item.agent === agent);
    if (group === undefined) {
      const known = projects.find((item) => item.path === project);
      const place = project === null ? null : (known?.name ?? projectName(project));
      const label = [agent === null ? null : `Агент ${agent}`, place]
        .filter((part) => part !== null)
        .join(' · ');
      group = { project, agent, label, entries: [] };
      groups.push(group);
    }
    group.entries.push(entry);
  }
  return groups;
}

export interface MemoryState {
  /** The whole memory, as `memory.list` without `cwd` returns it. */
  entries: MemoryEntry[];
  loaded: boolean;
  /** A change or an export is in flight. */
  busy: boolean;
  error: string | null;
  /** File written by the last export. */
  savedPath: string | null;

  /** Loads the whole memory. */
  refresh(): Promise<void>;
  /**
   * Saves a fact, global or for the project folder.
   *
   * @returns the entry, or `null` when the harness refused it (the error is in `error`)
   */
  add(text: string, project: string | null): Promise<MemoryEntry | null>;
  update(id: string, text: string): Promise<MemoryEntry | null>;
  /**
   * Deletes an entry by id or a prefix of it.
   *
   * @returns the deleted id and, when it was known, the entry; `null` when refused
   */
  remove(id: string): Promise<{ id: string; entry: MemoryEntry | null } | null>;
  /** Exports the whole memory to Markdown: text from the harness, written by main. */
  exportMarkdown(): Promise<void>;
  dismissError(): void;
}

export type MemoryStore = StoreApi<MemoryState>;

export function createMemoryStore(api: HarnessApi, workspace: WorkspaceStore): MemoryStore {
  const store = createStore<MemoryState>()((set, get) => {
    /** Runs a change, then reloads the list; a refusal becomes `error`. */
    async function change<T>(action: () => Promise<T>): Promise<T | null> {
      set({ busy: true, error: null, savedPath: null });
      try {
        const result = await action();
        await load();
        return result;
      } catch (error) {
        set({ error: describe(error) });
        return null;
      } finally {
        set({ busy: false });
      }
    }

    async function load(): Promise<void> {
      const { entries } = await api.memory.list({});
      set({ entries, loaded: true });
    }

    return {
      entries: [],
      loaded: false,
      busy: false,
      error: null,
      savedPath: null,

      async refresh() {
        try {
          await load();
        } catch (error) {
          set({ error: describe(error) });
        }
      },

      add(text, project) {
        return change(() =>
          api.memory.add(
            project === null ? { text, scope: 'global' } : { text, scope: 'project', cwd: project },
          ),
        );
      },

      update(id, text) {
        return change(() => api.memory.update({ id, text }));
      },

      remove(id) {
        return change(async () => {
          if (!get().loaded) {
            await load();
          }
          const known = get().entries.filter(
            (item) => item.id.startsWith(id) || item.shortId.startsWith(id),
          );
          const deleted = await api.memory.delete({ id });
          const entry = known.find((item) => item.id === deleted.id) ?? null;
          return { id: deleted.id, entry };
        });
      },

      async exportMarkdown() {
        set({ busy: true, error: null, savedPath: null });
        try {
          const { markdown } = await api.memory.export({});
          const request = {
            markdown,
            title: 'Память harness',
            defaultPath: exportFileName('memory', 'markdown'),
          };
          set({ savedPath: await api.export.markdown(request) });
        } catch (error) {
          set({ error: describe(error) });
        } finally {
          set({ busy: false });
        }
      },

      dismissError() {
        set({ error: null });
      },
    };
  });

  // The model changes the memory during turns; an open list follows.
  api.on('memory.changed', () => {
    if (store.getState().loaded) {
      void store.getState().refresh();
    }
  });
  workspace.subscribe((state, previous) => {
    if (state.connected && !previous.connected && store.getState().loaded) {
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
