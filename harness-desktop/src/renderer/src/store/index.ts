import { useStore } from 'zustand';
import { createAgentsStore, type AgentsState } from './agents';
import { createChatStore, type ChatState } from './chat';
import { createCommandRunner } from './commands';
import { createExportStore, type ExportState } from './export';
import { createKnowledgeStore, type KnowledgeState } from './knowledge';
import { createMemoryStore, type MemoryState } from './memory';
import { createPanelStore, type PanelState } from './panel';
import { createProvidersStore, type ProvidersState } from './providers';
import { createSkillsStore, type SkillsState } from './skills';
import { createWorkflowsStore, type WorkflowsState } from './workflows';
import { createWorkspaceStore, type WorkspaceState } from './workspace';

export const workspace = createWorkspaceStore(window.harness);
export const chat = createChatStore(window.harness, workspace);
export const exporter = createExportStore(window.harness, workspace);
export const memory = createMemoryStore(window.harness, workspace);
export const knowledge = createKnowledgeStore(window.harness, workspace);
export const skills = createSkillsStore(window.harness, workspace);
export const providers = createProvidersStore(window.harness, workspace);
export const commands = createCommandRunner(
  window.harness,
  workspace,
  chat,
  exporter,
  memory,
  skills,
);
export const panel = createPanelStore(window.harness, workspace);
export const workflows = createWorkflowsStore(window.harness, workspace);
export const agents = createAgentsStore(window.harness, workspace, workflows);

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

export function useKnowledge<T>(selector: (state: KnowledgeState) => T): T {
  return useStore(knowledge, selector);
}

export function usePanel<T>(selector: (state: PanelState) => T): T {
  return useStore(panel, selector);
}

export function useProviders<T>(selector: (state: ProvidersState) => T): T {
  return useStore(providers, selector);
}

export function useSkills<T>(selector: (state: SkillsState) => T): T {
  return useStore(skills, selector);
}

export function useWorkflows<T>(selector: (state: WorkflowsState) => T): T {
  return useStore(workflows, selector);
}

export function useAgents<T>(selector: (state: AgentsState) => T): T {
  return useStore(agents, selector);
}
