import { createStore, type StoreApi } from 'zustand/vanilla';
import { isHarnessFailure, type HarnessApi, type KnowledgePick } from '@shared/api';
import { RpcErrorCode, type KnowledgeCollection } from '@shared/protocol';
import type { WorkspaceStore } from './workspace';

export interface IndexingProgress {
  done: number;
  total: number;
}

export interface KnowledgeExportOptions {
  format: 'bundle' | 'jsonl';
  vectors: boolean;
}

export interface KnowledgeState {
  /** Every collection, as `knowledge.list` without `cwd` returns it. */
  collections: KnowledgeCollection[];
  loaded: boolean;
  /** A change, an export or an import is in flight; an indexing is not: it runs on its own. */
  busy: boolean;
  importing: boolean;
  /** Progress by collection id; an import embeds under an id that is not listed yet. */
  progress: Record<string, IndexingProgress>;
  error: string | null;
  /** Outcome of the last export, import or indexing. */
  notice: string | null;

  refresh(): Promise<void>;
  /** Creates an empty collection, global or of the project folder; `false` when refused. */
  create(name: string, project: string | null): Promise<boolean>;
  /** Asks for folders or files, adds them and indexes the collection. */
  addSources(
    collection: KnowledgeCollection,
    kind: Exclude<KnowledgePick, 'bundle'>,
  ): Promise<void>;
  removeSource(collection: KnowledgeCollection, location: string): Promise<void>;
  setEnabled(collection: KnowledgeCollection, enabled: boolean): Promise<void>;
  /** Indexes new and changed documents; resolves when it is done or cancelled. */
  index(collection: KnowledgeCollection): Promise<void>;
  cancel(collection: KnowledgeCollection): Promise<void>;
  /** Asks where to save and writes the file; `false` when cancelled or refused. */
  exportTo(collection: KnowledgeCollection, options: KnowledgeExportOptions): Promise<boolean>;
  /** Asks for a bundle and creates a collection from it. */
  importBundle(): Promise<void>;
  /** Asks to confirm, then deletes the collection; the documents stay. */
  requestDelete(collection: KnowledgeCollection): void;
  dismiss(): void;
}

export type KnowledgeStore = StoreApi<KnowledgeState>;

export function createKnowledgeStore(api: HarnessApi, workspace: WorkspaceStore): KnowledgeStore {
  const store = createStore<KnowledgeState>()((set, get) => {
    async function load(): Promise<void> {
      const { collections } = await api.knowledge.list({});
      const { progress, importing } = get();
      // Progress of a finished indexing goes; that of an import belongs to no listed collection.
      const running = Object.entries(progress).filter(
        ([id]) => collections.find((item) => item.id === id)?.indexing ?? importing,
      );
      set({ collections, loaded: true, progress: Object.fromEntries(running) });
    }

    /** Runs a change, then reloads the list; a refusal becomes `error` and gives `null`. */
    async function change<T>(action: () => Promise<T>): Promise<T | null> {
      set({ busy: true, error: null, notice: null });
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

    return {
      collections: [],
      loaded: false,
      busy: false,
      importing: false,
      progress: {},
      error: null,
      notice: null,

      async refresh() {
        try {
          await load();
        } catch (error) {
          set({ error: describe(error) });
        }
      },

      async create(name, project) {
        const created = await change(() =>
          api.knowledge.create(
            project === null ? { name, scope: 'global' } : { name, scope: 'project', cwd: project },
          ),
        );
        return created !== null;
      },

      async addSources(collection, kind) {
        const addSources = await api.dialog.pickKnowledge(kind);
        if (addSources.length === 0) {
          return;
        }
        const updated = await change(() =>
          api.knowledge.update({ collection: collection.id, addSources }),
        );
        if (updated !== null) {
          await get().index(updated);
        }
      },

      async removeSource(collection, location) {
        // The harness drops the documents of the source at once, nothing is left to index.
        await change(() =>
          api.knowledge.update({ collection: collection.id, removeSources: [location] }),
        );
      },

      async setEnabled(collection, enabled) {
        await change(() => api.knowledge.update({ collection: collection.id, enabled }));
      },

      async index({ id, name }) {
        set({
          error: null,
          notice: null,
          collections: get().collections.map((item) =>
            item.id === id ? { ...item, indexing: true } : item,
          ),
        });
        try {
          const result = await api.knowledge.index({ collection: id });
          set({
            notice: result.cancelled
              ? `${name}: индексация остановлена, готово документов: ${String(result.indexed)}`
              : `${name}: проиндексировано документов: ${String(result.indexed)}, без изменений: ${String(result.unchanged)}`,
          });
        } catch (error) {
          set({ error: describe(error) });
        }
        await get().refresh();
      },

      async cancel({ id }) {
        try {
          await api.knowledge.cancel({ collection: id });
        } catch (error) {
          set({ error: describe(error) });
        }
      },

      async exportTo({ id, name }, { format, vectors }) {
        const path = await api.dialog.saveFile({
          title: `Выгрузка коллекции ${name}`,
          defaultPath: `${name}.${format === 'bundle' ? 'zip' : 'jsonl'}`,
        });
        if (path === null) {
          return false;
        }
        const exported = await change(() =>
          api.knowledge.export({ collection: id, path, format, vectors }),
        );
        if (exported !== null) {
          set({ notice: `Сохранено: ${exported.file}` });
        }
        return exported !== null;
      },

      async importBundle() {
        const [path] = await api.dialog.pickKnowledge('bundle');
        if (path === undefined) {
          return;
        }
        const project = workspace.getState().prefs.activeProject;
        set({ importing: true });
        const imported = await change(async () => {
          try {
            return await api.knowledge.import(project === null ? { path } : { path, cwd: project });
          } finally {
            set({ importing: false });
          }
        });
        if (imported !== null) {
          set({
            notice: `Загружена коллекция ${imported.collection}, документов: ${String(imported.documents)}`,
          });
        }
      },

      requestDelete({ id, name }) {
        workspace.getState().requestConfirm({
          title: 'Удалить коллекцию?',
          message: `Индекс коллекции ${name} будет удалён. Сами документы останутся на месте.`,
          confirmLabel: 'Удалить',
          danger: true,
          onConfirm: async () => {
            await change(() => api.knowledge.delete({ collection: id }));
          },
        });
      },

      dismiss() {
        set({ error: null, notice: null });
      },
    };
  });

  api.on('knowledge.progress', ({ collectionId, done, total }) => {
    const { progress } = store.getState();
    store.setState({ progress: { ...progress, [collectionId]: { done, total } } });
  });
  // A session added from the sidebar changes the collections too; an open list follows.
  api.on('knowledge.changed', () => {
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
    return error.code === RpcErrorCode.KNOWLEDGE_REQUIRES_PROJECT
      ? 'Это коллекция проекта: откройте проект и загрузите её там'
      : error.message;
  }
  return error instanceof Error ? error.message : String(error);
}
