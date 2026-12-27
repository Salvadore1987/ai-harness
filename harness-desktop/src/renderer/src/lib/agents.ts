import type { AgentDefinition, AgentProblem, ProviderKind } from '@shared/protocol';
import { MODE_LABEL } from './modes';
import { workflowNameError } from './workflowEditor';

/** Fields of the form that show their problems themselves. */
export type AgentField =
  'name' | 'description' | 'provider' | 'model' | 'skills' | 'permissionMode' | 'memory';

const FIELDS: readonly string[] = [
  'name',
  'description',
  'provider',
  'model',
  'skills',
  'permissionMode',
  'memory',
] satisfies AgentField[];

/** Problems that name a wrong value rather than the field it is in. */
const FIELD_OF_KIND: Record<string, AgentField> = {
  invalid_name: 'name',
  unknown_provider: 'provider',
  unknown_skill: 'skills',
};

/** Permission modes with the names of the mode switch of the chat. */
export const AGENT_MODES: Record<NonNullable<AgentDefinition['permissionMode']>, string> = {
  plan: `${MODE_LABEL.plan}: только читает`,
  default: `${MODE_LABEL.manual}: спрашивает перед каждым изменением`,
  acceptEdits: `${MODE_LABEL['accept-edits']}: правит файлы проекта сам`,
  auto: `${MODE_LABEL.auto}: спрашивает только об опасном`,
};

export const AGENT_MEMORY: Record<NonNullable<AgentDefinition['memory']>, string> = {
  user: 'общая для всех проектов',
  project: 'своя в каждом проекте',
};

/** Why an agent cannot take this name; `null` when it can. */
export function agentNameError(name: string): string | null {
  // The rule of the file names is the same.
  return name === '' ? 'Введите имя агента' : workflowNameError(name);
}

/** `base` if it is free, otherwise the first free `base-N`, never longer than a name may be. */
export function freeAgentName(taken: readonly string[], base: string): string {
  let name = base.slice(0, 64);
  for (let number = 2; taken.includes(name); number += 1) {
    const suffix = `-${String(number)}`;
    name = base.slice(0, 64 - suffix.length) + suffix;
  }
  return name;
}

export function emptyAgent(name: string): AgentDefinition {
  return {
    name,
    description: '',
    provider: '',
    model: '',
    thinking: false,
    skills: [],
    systemPrompt: '',
    extra: {},
  };
}

/**
 * The agent with other values. `undefined` removes a field; a value the harness did not know is
 * kept in `extra` under the name of the field and gives way to the chosen one.
 */
export function updateAgent(
  definition: AgentDefinition,
  change: { [K in keyof AgentDefinition]?: AgentDefinition[K] | undefined },
): AgentDefinition {
  const extra = Object.fromEntries(
    Object.entries(definition.extra).filter(([field]) => !(field in change)),
  );
  return Object.fromEntries(
    Object.entries({ ...definition, extra, ...change }).filter(([, value]) => value !== undefined),
  ) as unknown as AgentDefinition;
}

/** Whether two agents would give the same file; the order of the fields does not matter. */
export function sameAgent(one: AgentDefinition, other: AgentDefinition): boolean {
  const keys = new Set([...Object.keys(one), ...Object.keys(other)]) as Set<keyof AgentDefinition>;
  return [...keys].every((key) => JSON.stringify(one[key]) === JSON.stringify(other[key]));
}

function fieldOf(problem: AgentProblem): string | undefined {
  return FIELD_OF_KIND[problem.kind] ?? problem.detail;
}

/** Descriptions of the problems of a field. */
export function fieldProblems(problems: readonly AgentProblem[], field: AgentField): string[] {
  return problems.filter((problem) => fieldOf(problem) === field).map((problem) => problem.message);
}

/** Descriptions of the problems no field of the form shows. */
export function otherProblems(problems: readonly AgentProblem[]): string[] {
  return problems
    .filter((problem) => !FIELDS.includes(fieldOf(problem) ?? ''))
    .map((problem) => problem.message);
}

/** Claude Code knows the models of the provider, so an exported agent works there as it is. */
export function hasClaudeModels(kind: ProviderKind | undefined): boolean {
  return kind === 'claude-code' || kind === 'anthropic';
}
