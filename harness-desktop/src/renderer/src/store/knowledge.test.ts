import { beforeEach, describe, expect, it } from 'vitest';
import { createStore } from 'zustand/vanilla';
import type { HarnessApi, HarnessFailure } from '@shared/api';
import type { KnowledgeCollection, KnowledgeIndexing } from '@shared/protocol';
import { createKnowledgeStore, type KnowledgeStore } from './knowledge';
import type { ConfirmRequest, WorkspaceStore } from './workspace';

const DOCS: KnowledgeCollection = {
  id: 'c1',
  name: 'docs',
  scope: 'global',
  project: null,
  sources: [],
  embeddingModel: 'qwen3-embedding:0.6b',
  dimensions: 1024,
  enabled: true,
  documents: 0,
  sizeBytes: 0,
  indexing: false,
};
const DONE: KnowledgeIndexing = {
  collection: 'docs',
  indexed: 2,
  removed: 0,
  unchanged: 1,
  chunks: 4,
  cancelled: false,
};

/** Harness double over an in-memory list; records the calls. */
class Fixture {
  readonly calls: [string, unknown][] = [];
  readonly listeners = new Map<string, (params: unknown) => void>();
  collections: KnowledgeCollection[] = [DOCS];
  picked: string[] = [];
  saveAs: string | null = null;
  failure: HarnessFailure | null = null;
  confirm: ConfirmRequest | null = null;
  /** Ends the indexing or the import in flight. */
  finish: (result?: KnowledgeIndexing) => void = () => undefined;

  readonly workspace = createStore(() => ({
    connected: true,
    prefs: { activeProject: '/work/app' },
    requestConfirm: (request: ConfirmRequest) => {
      this.confirm = request;
    },
  }));

  private call<T>(name: string, params: unknown, result: () => T | Promise<T>): Promise<T> {
    this.calls.push([name, params]);
    // eslint-disable-next-line @typescript-eslint/prefer-promise-reject-errors -- preload rejects with plain HarnessFailure objects
    return this.failure === null ? Promise.resolve(result()) : Promise.reject(this.failure);
  }

  readonly api = {
    on: (method: string, listener: (params: unknown) => void) => {
      this.listeners.set(method, listener);
      return () => undefined;
    },
    dialog: {
      pickKnowledge: () => Promise.resolve(this.picked),
      saveFile: () => Promise.resolve(this.saveAs),
    },
    knowledge: {
      list: () => Promise.resolve({ collections: this.collections }),
      create: (params: unknown) => this.call('create', params, () => DOCS),
      update: (params: unknown) => this.call('update', params, () => DOCS),
      delete: (params: unknown) =>
        this.call('delete', params, () => {
          this.collections = [];
          return DOCS;
        }),
      index: (params: unknown) =>
        this.call(
          'index',
          params,
          () =>
            new Promise<KnowledgeIndexing>((resolve) => {
              this.collections = [{ ...DOCS, indexing: true }];
              this.finish = (result = DONE) => {
                this.collections = [{ ...DOCS, documents: result.indexed }];
                resolve(result);
              };
            }),
        ),
      cancel: (params: unknown) => this.call('cancel', params, () => ({ cancelled: true })),
      export: (params: { path: string }) =>
        this.call('export', params, () => ({ file: params.path })),
      import: (params: unknown) =>
        this.call(
          'import',
          params,
          () =>
            new Promise((resolve) => {
              this.finish = () => resolve({ collection: 'docs-2', documents: 3 });
            }),
        ),
    },
  };

  progress(collectionId: string, done: number): void {
    this.listeners.get('knowledge.progress')?.({
      collectionId,
      collection: 'docs',
      done,
      total: 3,
    });
  }
}

const flush = () => new Promise((resolve) => setTimeout(resolve, 0));

describe('knowledge store', () => {
  let fixture: Fixture;
  let store: KnowledgeStore;

  beforeEach(async () => {
    fixture = new Fixture();
    store = createKnowledgeStore(
      fixture.api as unknown as HarnessApi,
      fixture.workspace as unknown as WorkspaceStore,
    );
    await store.getState().refresh();
  });

  it('creates a collection in its scope and keeps a refusal as the error', async () => {
    // Act
    const global = await store.getState().create('docs', null);
    const project = await store.getState().create('docs', '/work/app');
    fixture.failure = { code: 200010, message: 'Имя занято', harnessCode: '200010' };
    const refused = await store.getState().create('docs', null);

    // Assert
    expect([global, project, refused]).toEqual([true, true, false]);
    expect(fixture.calls.slice(0, 2)).toEqual([
      ['create', { name: 'docs', scope: 'global' }],
      ['create', { name: 'docs', scope: 'project', cwd: '/work/app' }],
    ]);
    expect(store.getState()).toMatchObject({ error: 'Имя занято', busy: false });
  });

  it('adds the picked folder and indexes it with progress', async () => {
    // Arrange
    fixture.picked = ['/work/docs'];

    // Act
    const adding = store.getState().addSources(DOCS, 'folder');
    await flush();
    fixture.progress('c1', 1);
    fixture.listeners.get('knowledge.changed')?.({});
    await flush();
    const running = store.getState();
    fixture.finish();
    await adding;

    // Assert
    expect(fixture.calls).toEqual([
      ['update', { collection: 'c1', addSources: ['/work/docs'] }],
      ['index', { collection: 'c1' }],
    ]);
    expect(running.collections[0]?.indexing).toBe(true);
    expect(running).toMatchObject({ busy: false, progress: { c1: { done: 1, total: 3 } } });
    expect(store.getState().progress).toEqual({});
    expect(store.getState().collections[0]).toMatchObject({ documents: 2, indexing: false });
    expect(store.getState().notice).toBe('docs: проиндексировано документов: 2, без изменений: 1');
  });

  it('changes nothing when a dialog is cancelled', async () => {
    // Act
    await store.getState().addSources(DOCS, 'file');
    await store.getState().importBundle();
    const exported = await store.getState().exportTo(DOCS, { format: 'bundle', vectors: true });

    // Assert
    expect(exported).toBe(false);
    expect(fixture.calls).toEqual([]);
  });

  it('stops an indexing and says how far it got', async () => {
    // Arrange
    const indexing = store.getState().index(DOCS);
    await flush();

    // Act
    await store.getState().cancel(DOCS);
    fixture.finish({ ...DONE, indexed: 1, cancelled: true });
    await indexing;

    // Assert
    expect(fixture.calls.at(-1)).toEqual(['cancel', { collection: 'c1' }]);
    expect(store.getState().notice).toBe('docs: индексация остановлена, готово документов: 1');
  });

  it('brings the collection back when the indexing fails', async () => {
    // Arrange
    fixture.failure = { code: 300013, message: 'Модель не установлена', harnessCode: '300013' };

    // Act
    await store.getState().index(DOCS);

    // Assert
    expect(store.getState().error).toBe('Модель не установлена');
    expect(store.getState().collections).toEqual([DOCS]);
  });

  it('exports to the chosen file', async () => {
    // Arrange
    fixture.saveAs = '/out/docs.jsonl';

    // Act
    const exported = await store.getState().exportTo(DOCS, { format: 'jsonl', vectors: false });

    // Assert
    expect(exported).toBe(true);
    expect(fixture.calls).toEqual([
      ['export', { collection: 'c1', path: '/out/docs.jsonl', format: 'jsonl', vectors: false }],
    ]);
    expect(store.getState().notice).toBe('Сохранено: /out/docs.jsonl');
  });

  it('keeps the progress of an import, whose collection is not listed yet', async () => {
    // Arrange
    fixture.picked = ['/in/docs.zip'];

    // Act
    const importing = store.getState().importBundle();
    await flush();
    fixture.progress('new', 2);
    await store.getState().refresh();
    const running = store.getState();
    fixture.finish();
    await importing;

    // Assert
    expect(fixture.calls).toEqual([['import', { path: '/in/docs.zip', cwd: '/work/app' }]]);
    expect(running).toMatchObject({ importing: true, progress: { new: { done: 2, total: 3 } } });
    expect(store.getState()).toMatchObject({
      importing: false,
      progress: {},
      notice: 'Загружена коллекция docs-2, документов: 3',
    });
  });

  it('deletes only after the confirmation', async () => {
    // Act
    store.getState().requestDelete(DOCS);
    const before = fixture.calls.length;
    await fixture.confirm?.onConfirm();

    // Assert
    expect(before).toBe(0);
    expect(fixture.calls).toEqual([['delete', { collection: 'c1' }]]);
    expect(store.getState().collections).toEqual([]);
  });
});
