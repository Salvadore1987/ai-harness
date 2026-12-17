import { useStore } from 'zustand';
import { createWorkspaceStore, type WorkspaceState } from './workspace';

export const workspace = createWorkspaceStore(window.harness);

export function useWorkspace<T>(selector: (state: WorkspaceState) => T): T {
  return useStore(workspace, selector);
}
