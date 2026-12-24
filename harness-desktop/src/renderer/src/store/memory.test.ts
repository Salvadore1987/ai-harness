import { describe, expect, it } from 'vitest';
import { createStore } from 'zustand/vanilla';
import type { HarnessApi, HarnessFailure } from '@shared/api';
import type { ExportFileRequest } from '@shared/export';
import type { MemoryEntry, MemoryScope } from '@shared/protocol';
import { createMemoryStore, memoryGroups, type MemoryStore } from './memory';
import type { WorkspaceStore } from './workspace';

function entry(id: string, scope: MemoryScope, project: string | null, text: string): MemoryEntry {
  const at = '2026-12-18T10:00:00Z';
  return { id, shortId: id.slice(0, 8), scope, project, text, createdAt: at, updatedAt: at };
}

const GLOBAL = entry('0193aaaa-0001', 'global', null, 'Отвечай по-русски');
const APP = entry('0193bbbb-0002', 'project', '/work/app', 'Сборка: ./gradlew build');

type Listener = (params: unknown) => void;

/** Harness double over an in-memory list; records the calls. */
class Fixture {
  readonly calls: string[] = [];
  readonly files: { format: string; request: ExportFileRequest }[] = [];
  entries: MemoryEntry[] = [GLOBAL, APP];
  failure: HarnessFailure | null = null;
  readonly listeners = new Map<string, Listener>();
  readonly workspace = createStore(() => ({ connected: true }));

  readonly api = {
    on: (method: string, listener: Listener) => {
      this.listeners.set(method, listener);
      return () => undefined;
    },
    memory: {
      list: (params: { cwd?: string }) => {
        this.calls.push(`list ${params.cwd ?? '*'}`);
        return Promise.resolve({ entries: this.entries });
      },
      add: (params: { text: string; scope?: MemoryScope; cwd?: string }) => {
        this.calls.push(`add ${params.scope ?? ''} ${params.cwd ?? ''} ${params.text}`);
        if (this.failure !== null) {
          // eslint-disable-next-line @typescript-eslint/prefer-promise-reject-errors -- preload rejects with plain HarnessFailure objects
          return Promise.reject(this.failure);
        }
        const added = entry(
          '0193cccc-0003',
          params.scope ?? 'global',
          params.cwd ?? null,
          params.text,
        );
        this.entries = [...this.entries, added];
        return Promise.resolve(added);
      },
      update: ({ id, text }: { id: string; text: string }) => {
        this.calls.push(`update ${id} ${text}`);
        this.entries = this.entries.map((item) => (item.id === id ? { ...item, text } : item));
        return Promise.resolve(this.entries.find((item) => item.id === id));
      },
      delete: ({ id }: { id: string }) => {
        this.calls.push(`delete ${id}`);
        const deleted = this.entries.find((item) => item.id.startsWith(id));
        this.entries = this.entries.filter((item) => item !== deleted);
        return Promise.resolve({ id: deleted?.id ?? id });
      },
      export: () => Promise.resolve({ markdown: '# Память', path: null }),
    },
    export: {
      markdown: (request: ExportFileRequest) => {
        this.files.push({ format: 'markdown', request });
        return Promise.resolve('/out/memory.md');
      },
    },
  };

  store(): MemoryStore {
    return createMemoryStore(
      this.api as unknown as HarnessApi,
      this.workspace as unknown as WorkspaceStore,
    );
  }
}

const flush = () => new Promise((resolve) => setTimeout(resolve, 0));

describe('memoryGroups', () => {
  it('puts the global entries first and names projects as the sidebar does', () => {
    // Arrange
    const other = entry('0193dddd-0004', 'project', '/work/lib', 'Java 25');

    // Act
    const groups = memoryGroups([GLOBAL, APP, other], [{ path: '/work/app', name: 'Приложение' }]);

    // Assert
    expect(groups.map((group) => [group.project, group.label, group.entries.length])).toEqual([
      [null, 'Общая', 1],
      ['/work/app', 'Приложение', 1],
      ['/work/lib', 'lib', 1],
    ]);
  });

  it('gives an agent groups of its own after the shared ones', () => {
    // Arrange
    const own = { ...entry('0193eeee-0005', 'global', null, 'Факт'), agent: 'coder' };
    const local = { ...APP, id: '0193ffff-0006', agent: 'coder' };

    // Act
    const groups = memoryGroups([own, local, GLOBAL, APP], []);

    // Assert
    expect(groups.map((group) => [group.agent, group.label, group.entries.length])).toEqual([
      [null, 'Общая', 1],
      [null, 'app', 1],
      ['coder', 'Агент coder', 1],
      ['coder', 'Агент coder · app', 1],
    ]);
  });

  it('keeps an empty global group to add the first fact to', () => {
    // Act
    const groups = memoryGroups([], []);

    // Assert
    expect(groups).toEqual([{ project: null, agent: null, label: 'Общая', entries: [] }]);
  });
});

describe('memory store', () => {
  it('adds a global and a project fact and reloads the whole memory', async () => {
    // Arrange
    const fixture = new Fixture();
    const store = fixture.store();

    // Act
    await store.getState().add('Тесты по AAA', null);
    await store.getState().add('Порт 8080', '/work/app');

    // Assert
    expect(fixture.calls).toEqual([
      'add global  Тесты по AAA',
      'list *',
      'add project /work/app Порт 8080',
      'list *',
    ]);
    expect(store.getState().entries.map((item) => item.text)).toEqual([
      'Отвечай по-русски',
      'Сборка: ./gradlew build',
      'Тесты по AAA',
      'Порт 8080',
    ]);
  });

  it('edits and deletes an entry by a prefix of its id', async () => {
    // Arrange
    const fixture = new Fixture();
    const store = fixture.store();

    // Act
    await store.getState().update(GLOBAL.id, 'Отвечай кратко');
    const removed = await store.getState().remove('0193bb');

    // Assert
    expect(removed).toEqual({ id: APP.id, entry: APP });
    expect(store.getState().entries.map((item) => item.text)).toEqual(['Отвечай кратко']);
  });

  it('keeps a refusal of the harness as the error', async () => {
    // Arrange
    const fixture = new Fixture();
    fixture.failure = { code: 200005, message: 'Текст памяти пуст', harnessCode: '200005' };
    const store = fixture.store();

    // Act
    const added = await store.getState().add(' ', null);

    // Assert
    expect(added).toBeNull();
    expect(store.getState()).toMatchObject({ error: 'Текст памяти пуст', busy: false });
  });

  it('follows the changes the model makes once the list is open', async () => {
    // Arrange
    const fixture = new Fixture();
    const store = fixture.store();
    fixture.listeners.get('memory.changed')?.({});
    await store.getState().refresh();
    fixture.calls.length = 0;

    // Act
    fixture.listeners.get('memory.changed')?.({});
    await flush();

    // Assert
    expect(fixture.calls).toEqual(['list *']);
  });

  it('exports the whole memory to Markdown through main', async () => {
    // Arrange
    const fixture = new Fixture();
    const store = fixture.store();

    // Act
    await store.getState().exportMarkdown();

    // Assert
    expect(fixture.files).toEqual([
      {
        format: 'markdown',
        request: { markdown: '# Память', title: 'Память harness', defaultPath: 'memory.md' },
      },
    ]);
    expect(store.getState().savedPath).toBe('/out/memory.md');
  });
});
