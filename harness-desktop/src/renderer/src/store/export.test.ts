import { describe, expect, it } from 'vitest';
import { createStore } from 'zustand/vanilla';
import type { ExportFileRequest } from '@shared/export';
import type { HarnessApi, HarnessFailure } from '@shared/api';
import { defaultPrefs } from '@shared/prefs';
import type { SessionExportParams, SessionState } from '@shared/protocol';
import { createExportStore, type ExportStore } from './export';
import type { WorkspaceStore } from './workspace';

const CHATS = '/home/.harness/chats';

const SESSION: SessionState = {
  sessionId: 's-1',
  title: 'Заголовок harness',
  cwd: '/work/app',
  provider: 'ollama',
  model: 'qwen3.5:27b',
  mode: 'manual',
  thinkingEnabled: false,
  thinkingSupported: true,
  toolsSupported: true,
  memoryEnabled: true,
  knowledgeEnabled: true,
  agentAutostart: false,
};

/** Records the export requests; `saveAs` is what the save dialog of main returns. */
class Fixture {
  readonly exports: SessionExportParams[] = [];
  readonly files: { format: string; request: ExportFileRequest }[] = [];
  saveAs: string | null = '/out/file';
  failure: HarnessFailure | null = null;

  readonly workspace = createStore(() => ({
    session: SESSION,
    chatsDirectory: CHATS,
    prefs: { ...defaultPrefs(), titles: { 's-1': 'Своё название' } },
    sessionsByCwd: {},
  }));

  readonly api = {
    session: {
      export: (params: SessionExportParams) => {
        this.exports.push(params);
        return this.failure === null
          ? Promise.resolve({ markdown: '# Сессия', path: null })
          : // eslint-disable-next-line @typescript-eslint/prefer-promise-reject-errors -- preload rejects with plain HarnessFailure objects
            Promise.reject(this.failure);
      },
    },
    export: {
      markdown: (request: ExportFileRequest) => this.save('markdown', request),
      pdf: (request: ExportFileRequest) => this.save('pdf', request),
    },
  };

  store(): ExportStore {
    return createExportStore(
      this.api as unknown as HarnessApi,
      this.workspace as unknown as WorkspaceStore,
    );
  }

  private save(format: string, request: ExportFileRequest) {
    this.files.push({ format, request });
    return Promise.resolve(this.saveAs);
  }
}

describe('export store', () => {
  it('exports the open session to Markdown next to its project with the default flags', async () => {
    // Arrange
    const fixture = new Fixture();
    const store = fixture.store();
    store.getState().openCurrent();

    // Act
    await store.getState().run();

    // Assert
    expect(fixture.exports).toEqual([
      {
        sessionId: 's-1',
        includeThinking: false,
        includeTools: true,
        includeMemory: false,
        includeAgents: false,
      },
    ]);
    expect(fixture.files).toEqual([
      {
        format: 'markdown',
        request: {
          markdown: '# Сессия',
          title: 'Своё название',
          defaultPath: '/work/app/Своё название.md',
        },
      },
    ]);
    expect(store.getState()).toMatchObject({ target: null, busy: false, error: null });
  });

  it('prints a chat to PDF with the chosen flags and suggests only the file name', async () => {
    // Arrange
    const fixture = new Fixture();
    const store = fixture.store();
    store.getState().open({ sessionId: 'c-9', cwd: CHATS, title: 'Чат' });
    store.getState().setOptions({ format: 'pdf', thinking: true, tools: false, agents: true });

    // Act
    await store.getState().run();

    // Assert
    expect(fixture.exports).toEqual([
      {
        sessionId: 'c-9',
        includeThinking: true,
        includeTools: false,
        includeMemory: false,
        includeAgents: true,
      },
    ]);
    expect(fixture.files.map((file) => [file.format, file.request.defaultPath])).toEqual([
      ['pdf', 'Чат.pdf'],
    ]);
  });

  it('keeps the dialog open without a result when the save dialog is cancelled', async () => {
    // Arrange
    const fixture = new Fixture();
    fixture.saveAs = null;
    const store = fixture.store();
    store.getState().openCurrent();

    // Act
    await store.getState().run();

    // Assert
    expect(store.getState()).toMatchObject({ busy: false, error: null });
    expect(store.getState().target).not.toBeNull();
  });

  it('shows the harness error and writes nothing', async () => {
    // Arrange
    const fixture = new Fixture();
    fixture.failure = { code: 300003, message: 'Сессия не найдена', harnessCode: '300003' };
    const store = fixture.store();
    store.getState().openCurrent();

    // Act
    await store.getState().run();

    // Assert
    expect(store.getState().error).toBe('Сессия не найдена');
    expect(fixture.files).toEqual([]);
  });

  it('does not open for a session without stored turns', () => {
    // Arrange
    const fixture = new Fixture();
    fixture.workspace.setState({ session: { ...SESSION, sessionId: null } });
    const store = fixture.store();

    // Act
    const opened = store.getState().openCurrent();

    // Assert
    expect(opened).toBe(false);
    expect(store.getState().target).toBeNull();
  });
});
