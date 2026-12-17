import { useStore } from 'zustand';
import { createChatStore, type ChatState } from './chat';
import { createCommandRunner } from './commands';
import { createWorkspaceStore, type WorkspaceState } from './workspace';

export const workspace = createWorkspaceStore(window.harness);
export const chat = createChatStore(window.harness, workspace);
export const commands = createCommandRunner(window.harness, workspace, chat);

export function useWorkspace<T>(selector: (state: WorkspaceState) => T): T {
  return useStore(workspace, selector);
}

export function useChat<T>(selector: (state: ChatState) => T): T {
  return useStore(chat, selector);
}
