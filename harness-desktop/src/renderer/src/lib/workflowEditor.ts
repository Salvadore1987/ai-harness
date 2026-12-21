import type { WorkflowDefinition, WorkflowNode, WorkflowNodeType } from '@shared/protocol';
import { END, layout, type Point } from './workflows';

/** Rule of a node id in the file; `input` and `end` are taken by the templates and the graph. */
const NODE_ID = /^[a-z0-9_-]{1,64}$/;
const RESERVED = new Set(['input', END]);
/** Rule of a workflow name: it is also the name of its file. */
export const WORKFLOW_NAME = /^[a-z0-9-]{1,64}$/;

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
      node.prompt === undefined
        ? node
        : { ...node, prompt: node.prompt.replace(pattern, `{{${to}}}`) },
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
    nodes: mapTargets(rest, (targets) => targets.filter((target) => target !== id)),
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
