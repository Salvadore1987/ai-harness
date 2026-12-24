import { parse, stringify } from 'yaml';
import type { WorkflowDefinition, WorkflowNode, WorkflowNodeType } from '@shared/protocol';
import { END, layout, type Point } from './workflows';

/** Rule of a node id in the file; `input` and `end` are taken by the templates and the graph. */
const NODE_ID = /^[a-z0-9_-]{1,64}$/;
const RESERVED = new Set(['input', END]);

const FIRST_OUTCOMES: Record<WorkflowNodeType, Record<string, string[]>> = {
  agent: { done: [] },
  decision: { approved: [], rework: [] },
  join: { done: [] },
};

/** Why a node cannot take this id; `null` when it can. */
export function nodeIdError(
  definition: WorkflowDefinition,
  id: string,
  current?: string,
): string | null {
  if (!NODE_ID.test(id)) {
    return 'до 64 символов: строчные латинские буквы, цифры, _ и -';
  }
  if (RESERVED.has(id)) {
    return `имя ${id} занято`;
  }
  return id !== current && definition.nodes[id] !== undefined ? 'такой узел уже есть' : null;
}

/** Why an outcome cannot take this name; `null` when it can. */
export function outcomeError(node: WorkflowNode, name: string, current?: string): string | null {
  if (!NODE_ID.test(name)) {
    return 'до 64 символов: строчные латинские буквы, цифры, _ и -';
  }
  return name !== current && node.outcomes?.[name] !== undefined ? 'такой исход уже есть' : null;
}

/** Typed name as the rule wants it: lower case, spaces and `_` become `-`. */
export function normalizeName(text: string): string {
  return text.toLowerCase().replace(/[\s_]+/g, '-');
}

/** Why a workflow cannot take this name; `null` when it can. */
export function workflowNameError(name: string): string | null {
  if (name === '') {
    return 'Введите имя workflow';
  }
  if (name.length > 64) {
    return 'Имя длиннее 64 символов';
  }
  const wrong = [...new Set(name.replace(/[a-z0-9-]/g, ''))].join(' ');
  return wrong === ''
    ? null
    : `Недопустимые символы в имени: ${wrong}. Можно латинские буквы, цифры и дефис`;
}

/** First free name of the form `workflow-N`. */
export function freeWorkflowName(taken: readonly string[]): string {
  let number = 1;
  while (taken.includes(`workflow-${String(number)}`)) {
    number += 1;
  }
  return `workflow-${String(number)}`;
}

/** The workflow as the YAML of its file. */
export function formatWorkflow(definition: WorkflowDefinition): string {
  return stringify(definition);
}

const NODE_TYPES = new Set<unknown>(['agent', 'decision', 'join']);

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/**
 * Reads the YAML of a workflow, checking the shape the editor relies on; the graph rules are
 * checked by the server.
 */
export function parseWorkflow(
  text: string,
): { ok: true; definition: WorkflowDefinition } | { ok: false; error: string } {
  let value: unknown;
  try {
    value = parse(text);
  } catch (error) {
    return { ok: false, error: error instanceof Error ? error.message : String(error) };
  }
  if (!isRecord(value) || typeof value.name !== 'string' || !isRecord(value.nodes ?? {})) {
    return { ok: false, error: 'Нужны поля name (строка) и nodes (узлы по имени)' };
  }
  const nodes = (value.nodes ?? {}) as Record<string, unknown>;
  for (const [id, node] of Object.entries(nodes)) {
    if (!isRecord(node) || !NODE_TYPES.has(node.type)) {
      return { ok: false, error: `Узел ${id}: type должен быть agent, decision или join` };
    }
    const outcomes = node.outcomes ?? {};
    if (
      !isRecord(outcomes) ||
      !Object.values(outcomes).every(
        (targets) =>
          Array.isArray(targets) && targets.every((target) => typeof target === 'string'),
      )
    ) {
      return { ok: false, error: `Узел ${id}: outcomes — исходы со списками целей` };
    }
  }
  return { ok: true, definition: { ...value, nodes } as unknown as WorkflowDefinition };
}

/** An empty workflow: nodes are added in the editor. */
export function emptyWorkflow(name: string): WorkflowDefinition {
  return { name, nodes: {} };
}

/**
 * Adds a node of the type below the others; the first node becomes `start`.
 *
 * @returns the workflow and the id of the node
 */
export function addNode(
  definition: WorkflowDefinition,
  type: WorkflowNodeType,
): { definition: WorkflowDefinition; id: string } {
  let number = 1;
  while (definition.nodes[`${type}-${String(number)}`] !== undefined) {
    number += 1;
  }
  const id = `${type}-${String(number)}`;
  const points = Object.entries(layout(definition))
    .filter(([key]) => key !== END)
    .map(([, point]) => point);
  const position: Point = {
    x: 0,
    y: points.length === 0 ? 0 : Math.max(...points.map((point) => point.y)) + 110,
  };
  const node: WorkflowNode = {
    type,
    ...(type === 'join' ? {} : { prompt: '' }),
    outcomes: structuredClone(FIRST_OUTCOMES[type]),
    position,
  };
  return {
    id,
    definition: {
      ...definition,
      start: definition.start ?? id,
      nodes: { ...definition.nodes, [id]: node },
    },
  };
}

/** Changes the fields of a node. */
export function updateNode(
  definition: WorkflowDefinition,
  id: string,
  change: { [K in keyof WorkflowNode]?: WorkflowNode[K] | undefined },
): WorkflowDefinition {
  const node = definition.nodes[id];
  if (node === undefined) {
    return definition;
  }
  // An absent field is left out of the file rather than written empty.
  const next = Object.fromEntries(
    Object.entries({ ...node, ...change }).filter(([, value]) => value !== undefined),
  ) as unknown as WorkflowNode;
  return { ...definition, nodes: { ...definition.nodes, [id]: next } };
}

/** Gives the work of a node to an agent; the agent brings its own model, thinking and tools. */
export function assignAgent(
  definition: WorkflowDefinition,
  id: string,
  agent: string | undefined,
): WorkflowDefinition {
  return updateNode(definition, id, {
    agent,
    provider: undefined,
    model: undefined,
    thinking: undefined,
    tools: undefined,
  });
}

/** Maps every target list of every node. */
function mapTargets(
  nodes: Record<string, WorkflowNode>,
  change: (targets: string[]) => string[],
): Record<string, WorkflowNode> {
  return Object.fromEntries(
    Object.entries(nodes).map(([id, node]) => [
      id,
      node.outcomes === undefined
        ? node
        : {
            ...node,
            outcomes: Object.fromEntries(
              Object.entries(node.outcomes).map(([outcome, targets]) => [outcome, change(targets)]),
            ),
          },
    ]),
  );
}

/**
 * Renames a node in place: the order of the file, the links, `start` and the `{{id}}` of the
 * templates follow it.
 */
export function renameNode(
  definition: WorkflowDefinition,
  from: string,
  to: string,
): WorkflowDefinition {
  if (from === to || definition.nodes[from] === undefined) {
    return definition;
  }
  const renamed = Object.fromEntries(
    Object.entries(definition.nodes).map(([id, node]) => [id === from ? to : id, node]),
  );
  const linked = mapTargets(renamed, (targets) =>
    targets.map((target) => (target === from ? to : target)),
  );
  const pattern = new RegExp(`\\{\\{\\s*${from}\\s*\\}\\}`, 'g');
  const nodes = Object.fromEntries(
    Object.entries(linked).map(([id, node]) => [
      id,
      {
        ...node,
        ...(node.prompt === undefined ? {} : { prompt: node.prompt.replace(pattern, `{{${to}}}`) }),
        ...(node.onLimit === from ? { onLimit: to } : {}),
      },
    ]),
  );
  return { ...definition, ...(definition.start === from ? { start: to } : {}), nodes };
}

/** Removes a node and the links to it; a removed `start` leaves the workflow without one. */
export function removeNode(definition: WorkflowDefinition, id: string): WorkflowDefinition {
  const rest = Object.fromEntries(Object.entries(definition.nodes).filter(([key]) => key !== id));
  const { start, ...others } = definition;
  return {
    ...others,
    ...(start === undefined || start === id ? {} : { start }),
    nodes: Object.fromEntries(
      Object.entries(mapTargets(rest, (targets) => targets.filter((target) => target !== id))).map(
        ([key, node]) => {
          if (node.onLimit !== id) {
            return [key, node];
          }
          const kept = { ...node };
          delete kept.onLimit;
          return [key, kept];
        },
      ),
    ),
  };
}

/** Adds a target to an outcome; several targets start parallel branches. */
export function connect(
  definition: WorkflowDefinition,
  source: string,
  outcome: string,
  target: string,
): WorkflowDefinition {
  const targets = definition.nodes[source]?.outcomes?.[outcome];
  if (targets === undefined || targets.includes(target)) {
    return definition;
  }
  return setOutcome(definition, source, outcome, [...targets, target]);
}

export function disconnect(
  definition: WorkflowDefinition,
  source: string,
  outcome: string,
  target: string,
): WorkflowDefinition {
  const targets = definition.nodes[source]?.outcomes?.[outcome];
  if (targets === undefined) {
    return definition;
  }
  return setOutcome(
    definition,
    source,
    outcome,
    targets.filter((item) => item !== target),
  );
}

function setOutcome(
  definition: WorkflowDefinition,
  source: string,
  outcome: string,
  targets: string[],
): WorkflowDefinition {
  const outcomes = definition.nodes[source]?.outcomes ?? {};
  return updateNode(definition, source, { outcomes: { ...outcomes, [outcome]: targets } });
}

/** Adds an outcome without targets, named `outcome-N`. */
export function addOutcome(definition: WorkflowDefinition, source: string): WorkflowDefinition {
  const outcomes = definition.nodes[source]?.outcomes ?? {};
  let number = Object.keys(outcomes).length + 1;
  while (outcomes[`outcome-${String(number)}`] !== undefined) {
    number += 1;
  }
  return setOutcome(definition, source, `outcome-${String(number)}`, []);
}

/** Renames an outcome in place, keeping its targets and the order of the outcomes. */
export function renameOutcome(
  definition: WorkflowDefinition,
  source: string,
  from: string,
  to: string,
): WorkflowDefinition {
  const outcomes = definition.nodes[source]?.outcomes ?? {};
  return updateNode(definition, source, {
    outcomes: Object.fromEntries(
      Object.entries(outcomes).map(([name, targets]) => [name === from ? to : name, targets]),
    ),
  });
}

export function removeOutcome(
  definition: WorkflowDefinition,
  source: string,
  outcome: string,
): WorkflowDefinition {
  const outcomes = definition.nodes[source]?.outcomes ?? {};
  return updateNode(definition, source, {
    outcomes: Object.fromEntries(Object.entries(outcomes).filter(([name]) => name !== outcome)),
  });
}

/** Nodes an outcome of `source` may lead to: every node and `end`, not those already linked. */
export function targetChoices(
  definition: WorkflowDefinition,
  source: string,
  outcome: string,
): string[] {
  const taken = new Set(definition.nodes[source]?.outcomes?.[outcome] ?? []);
  return [...Object.keys(definition.nodes), END].filter((id) => !taken.has(id));
}
