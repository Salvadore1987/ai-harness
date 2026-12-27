import { beforeEach, describe, expect, it } from 'vitest';
import { createStore } from 'zustand/vanilla';
import type { FilePreview, HarnessApi, ProjectFileRequest } from '@shared/api';
import type { McpServerStatus } from '@shared/mcp';
import { defaultPrefs, type Layout, type Prefs } from '@shared/prefs';
import type { NotificationMap, ToolSummary } from '@shared/protocol';
import { createPanelStore, type PanelStore } from './panel';
import type { WorkspaceStore } from './workspace';

type Listener = (params: never) => void;

class FakeHarness {
  readonly listeners = new Map<string, Set<Listener>>();
  readonly reads: ProjectFileRequest[] = [];
  readonly revealed: ProjectFileRequest[] = [];
  snapshot: McpServerStatus[] = [];
  tools: ToolSummary[] = [{ name: 'read_file', description: '', source: 'builtin', server: null }];
  toolCalls = 0;
  files = new Map<string, FilePreview>();

  emit<M extends 'mcp.status'>(method: M, params: NotificationMap[M]): void {
    for (const listener of this.listeners.get(method) ?? []) {
      (listener as (value: NotificationMap[M]) => void)(params);
    }
  }

  readonly api = {
    on: (method: string, callback: Listener) => {
      const set = this.listeners.get(method) ?? new Set<Listener>();
      set.add(callback);
      this.listeners.set(method, set);
      return () => set.delete(callback);
    },
    mcpServers: () => Promise.resolve(this.snapshot),
    tools: {
      list: () => {
        this.toolCalls++;
        return Promise.resolve({ tools: this.tools });
      },
    },
    files: {
      read: (request: ProjectFileRequest) => {
        this.reads.push(request);
        return Promise.resolve(
          this.files.get(request.path) ?? { ok: false as const, problem: 'missing' as const },
        );
      },
      reveal: (request: ProjectFileRequest) => {
        this.revealed.push(request);
        return Promise.resolve(true);
      },
    },
  };
}

/** Only what the panel reads from the workspace. */
function fakeWorkspace(): WorkspaceStore {
  const store = createStore<{
    connected: boolean;
    prefs: Prefs;
    narrow: boolean;
    setLayout: (patch: Partial<Layout>, persist: boolean) => void;
    toggleRightPanel: () => void;
  }>()((set, get) => ({
    connected: false,
    narrow: false,
    prefs: { ...defaultPrefs(), activeProject: '/work/app' },
    setLayout: (patch) =>
      set({ prefs: { ...get().prefs, layout: { ...get().prefs.layout, ...patch } } }),
    toggleRightPanel: () =>
      get().setLayout({ rightVisible: !get().prefs.layout.rightVisible }, true),
  }));
  return store as unknown as WorkspaceStore;
}

const flush = () => new Promise((resolve) => setTimeout(resolve, 0));

function file(content: string): FilePreview {
  return {
    ok: true,
    file: `/work/app/${content}`,
    content,
    size: content.length,
    truncated: false,
  };
}

describe('panel store', () => {
  let harness: FakeHarness;
  let workspace: WorkspaceStore;
  let panel: PanelStore;

  beforeEach(() => {
    harness = new FakeHarness();
    workspace = fakeWorkspace();
    panel = createPanelStore(harness.api as unknown as HarnessApi, workspace);
  });

  it('loads the MCP snapshot and the tools when the harness connects', async () => {
    // Arrange
    harness.snapshot = [{ server: 'github', state: 'connecting' }];
    harness.emit('mcp.status', { server: 'github', state: 'connected', tools: 3 });

    // Act
    workspace.setState({ connected: true });
    await flush();

    // Assert
    expect(panel.getState().mcpServers).toEqual([
      { server: 'github', state: 'connected', tools: 3 },
    ]);
    expect(panel.getState().tools).toEqual(harness.tools);
  });

  it('follows MCP states and reloads the tools once a server connects', async () => {
    // Arrange
    workspace.setState({ connected: true });
    await flush();
    const before = harness.toolCalls;

    // Act
    harness.emit('mcp.status', { server: 'pg', state: 'failed', error: 'spawn failed' });
    harness.emit('mcp.status', { server: 'files', state: 'connected', tools: 2 });
    await flush();

    // Assert
    expect(panel.getState().mcpServers.map((item) => item.state)).toEqual(['failed', 'connected']);
    expect(harness.toolCalls).toBe(before + 1);
  });

  it('forgets the servers when the harness goes away', async () => {
    // Arrange
    workspace.setState({ connected: true });
    await flush();
    harness.emit('mcp.status', { server: 'github', state: 'connected', tools: 1 });

    // Act
    workspace.setState({ connected: false });

    // Assert
    expect(panel.getState().mcpServers).toEqual([]);
  });

  it('opens a file of the active project and shows the hidden panel', async () => {
    // Arrange
    harness.files.set('README.md', file('README.md'));
    workspace.getState().setLayout({ rightVisible: false }, true);

    // Act
    await panel.getState().openFile('README.md', 'diff');

    // Assert
    expect(harness.reads).toEqual([{ root: '/work/app', path: 'README.md' }]);
    expect(panel.getState().preview).toEqual({
      path: 'README.md',
      view: 'diff',
      file: file('README.md'),
      loading: false,
    });
    expect(panel.getState().tab).toBe('files');
    expect(workspace.getState().prefs.layout.rightVisible).toBe(true);
  });

  it('closes the preview when another project becomes active', async () => {
    // Arrange
    await panel.getState().openFile('README.md');
    await flush();

    // Act
    workspace.setState({ prefs: { ...workspace.getState().prefs, activeProject: '/work/other' } });

    // Assert
    expect(panel.getState().preview).toBeNull();
  });

  it('reveals a file of the active project in Finder', async () => {
    // Arrange
    const path = 'src/App.java';

    // Act
    const shown = await panel.getState().reveal(path);

    // Assert
    expect(shown).toBe(true);
    expect(harness.revealed).toEqual([{ root: '/work/app', path }]);
  });
});
