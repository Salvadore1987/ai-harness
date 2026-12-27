import { createStore, type StoreApi } from 'zustand/vanilla';
import type { FilePreview, HarnessApi } from '@shared/api';
import { applyMcpStatus, type McpServerStatus } from '@shared/mcp';
import type { ToolSummary } from '@shared/protocol';
import { rightPanelShown, type WorkspaceStore } from './workspace';

export type PreviewView = 'file' | 'diff';

export type PanelTab = 'files' | 'context' | 'tools';

export interface PreviewState {
  /** Path as the outputs list shows it: relative to the project or absolute. */
  path: string;
  view: PreviewView;
  /** `null` while the first read is in flight. */
  file: FilePreview | null;
  loading: boolean;
}

export interface PanelState {
  /** Tools the agent can call (`tools.list`), MCP ones included. */
  tools: ToolSummary[];
  mcpServers: McpServerStatus[];
  preview: PreviewState | null;
  /** Open tab of a project session; a chat has only the context. */
  tab: PanelTab;

  setTab(tab: PanelTab): void;
  refreshTools(): Promise<void>;
  /** Opens a file of the project or of the knowledge base in the panel, showing the panel if it was hidden. */
  openFile(path: string, view?: PreviewView): Promise<void>;
  /** Reads the open file again, after the agent changed it. */
  reloadPreview(): Promise<void>;
  setPreviewView(view: PreviewView): void;
  closePreview(): void;
  /** Shows such a file in Finder; `false` if it is gone or outside both. */
  reveal(path: string): Promise<boolean>;
  dispose(): void;
}

export type PanelStore = StoreApi<PanelState>;

/** The right panel over the harness API and main: tools, MCP servers, the file preview. */
export function createPanelStore(api: HarnessApi, workspace: WorkspaceStore): PanelStore {
  const subscriptions: (() => void)[] = [];
  // Reads overtaken by a newer one are dropped.
  let readCounter = 0;

  const store = createStore<PanelState>()((set, get) => ({
    tools: [],
    mcpServers: [],
    preview: null,
    tab: 'context',

    setTab(tab) {
      set({ tab });
    },

    async refreshTools() {
      if (!workspace.getState().connected) {
        return;
      }
      try {
        const { tools } = await api.tools.list({});
        set({ tools });
      } catch {
        // The list keeps what it had.
      }
    },

    async openFile(path, view = 'file') {
      const ws = workspace.getState();
      if (!rightPanelShown(ws)) {
        ws.toggleRightPanel();
      }
      set({ tab: 'files' });
      if (get().preview?.path === path) {
        set({ preview: { ...(get().preview as PreviewState), view } });
        await get().reloadPreview();
        return;
      }
      set({ preview: { path, view, file: null, loading: true } });
      await get().reloadPreview();
    },

    async reloadPreview() {
      const preview = get().preview;
      const root = workspace.getState().prefs.activeProject;
      if (preview === null) {
        return;
      }
      const read = ++readCounter;
      set({ preview: { ...preview, loading: true } });
      let file: FilePreview;
      try {
        file = await api.files.read({ root, path: preview.path });
      } catch {
        file = { ok: false, problem: 'unreadable' };
      }
      const current = get().preview;
      if (read === readCounter && current?.path === preview.path) {
        set({ preview: { ...current, file, loading: false } });
      }
    },

    setPreviewView(view) {
      const preview = get().preview;
      if (preview !== null) {
        set({ preview: { ...preview, view } });
      }
    },

    closePreview() {
      readCounter++;
      set({ preview: null });
    },

    async reveal(path) {
      const root = workspace.getState().prefs.activeProject;
      try {
        return await api.files.reveal({ root, path });
      } catch {
        return false;
      }
    },

    dispose() {
      for (const unsubscribe of subscriptions.splice(0)) {
        unsubscribe();
      }
    },
  }));

  const get = store.getState;
  const set = store.setState;

  async function onConnected(): Promise<void> {
    try {
      const servers = await api.mcpServers();
      // Notifications that came while the snapshot was on its way are newer: keep them.
      let merged = servers;
      for (const status of get().mcpServers) {
        merged = applyMcpStatus(merged, status);
      }
      set({ mcpServers: merged });
    } catch {
      // Notifications still fill the list.
    }
    await get().refreshTools();
  }

  subscriptions.push(
    api.on('mcp.status', (status) => {
      set({ mcpServers: applyMcpStatus(get().mcpServers, status) });
      if (status.state === 'connected') {
        // The server's tools join the list once it is connected.
        void get().refreshTools();
      }
    }),
    workspace.subscribe((state, previous) => {
      if (state.connected && !previous.connected) {
        void onConnected();
      } else if (!state.connected && previous.connected) {
        set({ mcpServers: [] });
      }
      if (state.prefs.activeProject !== previous.prefs.activeProject) {
        get().closePreview();
      }
    }),
  );
  if (workspace.getState().connected) {
    void onConnected();
  }

  return store;
}
