import { useStore } from 'zustand';
import { createChatStore, type ChatState } from './chat';
import { createCommandRunner } from './commands';
import { createExportStore, type ExportState } from './export';
import { createMemoryStore, type MemoryState } from './memory';
import { createPanelStore, type PanelState } from './panel';
import { createWorkspaceStore, type WorkspaceState } from './workspace';

export const workspace = createWorkspaceStore(window.harness);
export const chat = createChatStore(window.harness, workspace);
export const exporter = createExportStore(window.harness, workspace);
export const memory = createMemoryStore(window.harness, workspace);
export const commands = createCommandRunner(window.harness, workspace, chat, exporter, memory);
export const panel = createPanelStore(window.harness, workspace);

export function useWorkspace<T>(selector: (state: WorkspaceState) => T): T {
  return useStore(workspace, selector);
}

export function useChat<T>(selector: (state: ChatState) => T): T {
  return useStore(chat, selector);
}

export function useExport<T>(selector: (state: ExportState) => T): T {
  return useStore(exporter, selector);
}

export function useMemory<T>(selector: (state: MemoryState) => T): T {
  return useStore(memory, selector);
}

export function usePanel<T>(selector: (state: PanelState) => T): T {
  return useStore(panel, selector);
}
