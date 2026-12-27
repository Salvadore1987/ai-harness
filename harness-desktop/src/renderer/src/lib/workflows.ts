import type {
  AgentDefinition,
  WorkflowDefinition,
  WorkflowNode,
  WorkflowNodeState,
  WorkflowRun,
  WorkflowRunEvent,
  WorkflowRunStatus,
  WorkflowSummary,
} from '@shared/protocol';
import {
  appendText,
  appendToolCall,
  applyToolResult,
  changeAgent,
  outcomeOf,
  type AssistantBlock,
} from './chat';
import { AGENT_TOOL, changesFiles } from './tools';

/** Pseudo-node an outcome leads to when it ends the run. */
export const END = 'end';

/** Size of a node on the canvas, for the layout and the return lines. */
export const NODE_WIDTH = 220;
export const NODE_HEIGHT = 60;
const LAYER_GAP = 110;
const COLUMN_GAP = 260;

export interface Point {
  x: number;
  y: number;
}

export interface GraphEdge {
  id: string;
  source: string;
  target: string;
  outcome: string;
  /** Outcome name; shown only when the node has several outcomes. */
  label: string | null;
  /** Leads back to an earlier layer: drawn around the nodes, not through them. */
  back: boolean;
}

/** Layer of each node: its distance from `start`; unreachable nodes and `end` come last. */
function layers(definition: WorkflowDefinition): Record<string, number> {
  const depth: Record<string, number> = {};
  const queue = definition.start === undefined ? [] : [definition.start];
  if (definition.start !== undefined) {
    depth[definition.start] = 0;
  }
  while (queue.length > 0) {
    const id = queue.shift() as string;
    for (const target of targets(definition, id)) {
      if (target !== END && definition.nodes[target] !== undefined && !(target in depth)) {
        depth[target] = (depth[id] ?? 0) + 1;
        queue.push(target);
      }
    }
  }
  let last = Math.max(-1, ...Object.values(depth));
  const unreachable = Object.keys(definition.nodes).filter((id) => !(id in depth));
  if (unreachable.length > 0) {
    last += 1;
    unreachable.forEach((id) => (depth[id] = last));
  }
  depth[END] = last + 1;
  return depth;
}

function targets(definition: WorkflowDefinition, id: string): string[] {
  return Object.values(definition.nodes[id]?.outcomes ?? {}).flat();
}

/** Ids of the canvas: the nodes in file order, then `end` when an outcome leads there. */
export function graphNodes(definition: WorkflowDefinition): string[] {
  const ids = Object.keys(definition.nodes);
  const ends = ids.some((id) => targets(definition, id).includes(END));
  return ends ? [...ids, END] : ids;
}

/**
 * Where each node of the canvas stands: its `position`, otherwise a place in its layer, the
 * layers going down from `start` and centred on one axis; `end` is always given, below the rest.
 */
export function layout(definition: WorkflowDefinition): Record<string, Point> {
  const depth = layers(definition);
  const byLayer = new Map<number, string[]>();
  for (const id of graphNodes(definition)) {
    const layer = depth[id] ?? 0;
    byLayer.set(layer, [...(byLayer.get(layer) ?? []), id]);
  }
  const points: Record<string, Point> = {};
  for (const [layer, ids] of byLayer) {
    ids.forEach((id, index) => {
      points[id] = definition.nodes[id]?.position ?? {
        x: (index - (ids.length - 1) / 2) * COLUMN_GAP,
        y: layer * LAYER_GAP,
      };
    });
  }
  // `end` goes below every node: stored positions may reach its layer.
  const others = Object.entries(points).filter(([id]) => id !== END);
  points[END] = {
    x: 0,
    y: others.length === 0 ? 0 : Math.max(...others.map(([, point]) => point.y)) + LAYER_GAP,
  };
  return points;
}

export function graphEdges(definition: WorkflowDefinition): GraphEdge[] {
  const depth = layers(definition);
  return Object.entries(definition.nodes).flatMap(([source, node]) => {
    const outcomes = Object.entries(node.outcomes ?? {});
    return outcomes.flatMap(([outcome, list]) =>
      list.map((target) => ({
        id: `${source}:${outcome}:${target}`,
        source,
        target,
        outcome,
        label: outcomes.length > 1 ? outcome : null,
        back: (depth[target] ?? 0) <= (depth[source] ?? 0),
      })),
    );
  });
}

export interface LaunchSummary {
  /** Providers that get the project's data, with the nodes that send it. */
  providers: { provider: string; nodes: string[] }[];
  /** Nodes that may change files or run commands, with those tools; an agent has every tool. */
  writers: { node: string; tools: string[] }[];
}

/** Agents a folder sees, by name. */
export type FolderAgents = Readonly<Record<string, AgentDefinition>>;

/** The node may change files: the rule of the forks (`WorkflowForkRules`) on the server. */
export function nodeWrites(node: WorkflowNode, agents: FolderAgents): boolean {
  return node.agent === undefined
    ? (node.tools ?? []).some((tool) => changesFiles(tool))
    : agents[node.agent]?.permissionMode !== 'plan';
}

/** What the user must see before a run: where the data goes and who changes the files. */
export function launchSummary(definition: WorkflowDefinition, agents: FolderAgents): LaunchSummary {
  const providers = new Map<string, string[]>();
  const writers: LaunchSummary['writers'] = [];
  for (const [id, node] of Object.entries(definition.nodes)) {
    if (node.type !== 'agent') {
      continue;
    }
    const name = node.agent === undefined ? id : `${id} (агент ${node.agent})`;
    const provider =
      node.agent === undefined
        ? (node.provider ?? 'провайдер по умолчанию')
        : (agents[node.agent]?.provider ?? 'агент не найден');
    providers.set(provider, [...(providers.get(provider) ?? []), name]);
    if (nodeWrites(node, agents)) {
      writers.push({ node: name, tools: (node.tools ?? []).filter((tool) => changesFiles(tool)) });
    }
  }
  return { providers: [...providers].map(([provider, nodes]) => ({ provider, nodes })), writers };
}

/**
 * What a node did, in the blocks of the chat feed, the work of called agents in the cards of their
 * calls; stored texts and live fragments both fit.
 */
export function nodeFeed(events: readonly WorkflowRunEvent[], nodeId: string): AssistantBlock[] {
  let blocks: AssistantBlock[] = [];
  for (const event of events) {
    if (event.nodeId !== nodeId) {
      continue;
    }
    const { subagentId } = event;
    if (subagentId === undefined) {
      blocks = applyEvent(blocks, event);
    } else {
      blocks = changeAgent(blocks, subagentId, (work) =>
        event.kind === 'agentWaiting'
          ? { ...work, writer: event.writer ?? null }
          : { ...work, blocks: applyEvent(work.blocks, event) },
      );
    }
  }
  return blocks;
}

function applyEvent(blocks: AssistantBlock[], event: WorkflowRunEvent): AssistantBlock[] {
  if (event.kind === 'thinking' || event.kind === 'content') {
    return appendText(blocks, event.kind === 'thinking' ? 'thinking' : 'text', event.text ?? '');
  }
  if (event.kind === 'toolCall' && event.toolCall !== undefined) {
    return appendToolCall(blocks, {
      ...event.toolCall,
      ...(event.toolCall.name === AGENT_TOOL ? { agent: { blocks: [], writer: null } } : {}),
    });
  }
  if (event.kind === 'toolResult' && event.toolResult !== undefined) {
    const { callId, name } = event.toolResult;
    return applyToolResult(blocks, callId, name, outcomeOf(event.toolResult));
  }
  return blocks;
}

const RUN_STATUS: Record<WorkflowRunStatus, string> = {
  running: 'Выполняется',
  waiting: 'Ждёт вашего решения',
  completed: 'Готово',
  failed: 'Остановлен из-за ошибки',
  cancelled: 'Отменён',
  interrupted: 'Прерван',
};

/** Text colour of a run status. */
export const RUN_TONE: Record<WorkflowRunStatus, string> = {
  running: 'text-accent',
  waiting: 'text-accent',
  completed: 'text-ok',
  failed: 'text-danger',
  cancelled: 'text-muted',
  interrupted: 'text-muted',
};

/**
 * Where a run is: the nodes it works on now and how many nodes are done. A node sent back for
 * rework counts as not done again, so the number may go down; a completed run has all of them.
 */
export function runProgress(run: Pick<WorkflowRun, 'status' | 'active' | 'nodes' | 'definition'>): {
  stages: string[];
  done: number;
  total: number;
} {
  const ids = Object.keys(run.definition.nodes);
  const done = ids.filter((id) => run.nodes[id]?.status === 'completed').length;
  return {
    stages: run.active.filter((id) => run.definition.nodes[id] !== undefined),
    done: run.status === 'completed' ? ids.length : done,
    total: ids.length,
  };
}

const PLURAL = new Intl.PluralRules('ru');

/** `1 раз`, `3 раза`, `5 раз`. */
export function times(count: number): string {
  return `${String(count)} ${PLURAL.select(count) === 'few' ? 'раза' : 'раз'}`;
}

/** `1 из 2 этапов`, `1 из 1 этапа`. */
export function stagesText(done: number, total: number): string {
  return `${String(done)} из ${String(total)} ${PLURAL.select(total) === 'one' ? 'этапа' : 'этапов'}`;
}

/** `Продолжить с review`, `Продолжить со spec`: `со` before a hissing sound and a consonant. */
export function resumeText(nodeId: string | undefined): string {
  if (nodeId === undefined) {
    return 'Продолжить';
  }
  return `Продолжить ${/^[szсзшж][^aeiouyаеёиоуыэюя\d_-]/iu.test(nodeId) ? 'со' : 'с'} ${nodeId}`;
}

/** The node whose failure stopped the run; `undefined` when none failed. */
export function failedNode(run: Pick<WorkflowRun, 'nodes'>): string | undefined {
  return Object.keys(run.nodes).find((id) => run.nodes[id]?.status === 'failed');
}

/** Visits a node gets when `maxVisits` is absent, as in the harness. */
const DEFAULT_MAX_VISITS = 3;

/** Why a node failed, in words, and what to do about it. */
const FAILURES: Record<string, { title: string; hint: string }> = {
  visit_limit: {
    title: 'Узел исчерпал лимит посещений',
    hint: 'Ослабьте требования того, кто возвращает узел, поднимите maxVisits или продолжите запуск: продолжение даёт узлу ещё столько же посещений.',
  },
  outcome_missing: {
    title: 'Агент не выбрал исход даже после напоминания',
    hint: 'Напишите в промпте, когда какой исход выбирать, или возьмите модель, которая лучше вызывает инструменты.',
  },
  empty_answer: {
    title: 'Агент закончил ход пустым ответом даже после напоминания',
    hint: 'Выключите размышления у узла или возьмите другую модель.',
  },
  prompt_too_long: {
    title: 'Промпт узла не помещается в окно контекста модели',
    hint: 'Сократите промпт, уберите из него большие ответы других узлов или возьмите модель с большим окном.',
  },
  answer_cut_short: {
    title: 'Ответ модели оборвался на середине',
    hint: 'Продолжите запуск. Если повторяется, проверьте модель и её сервер.',
  },
  unknown_tool: {
    title: 'У узла указан инструмент, которого нет в harness',
    hint: 'Уберите инструмент из узла или подключите MCP-сервер, который его даёт.',
  },
};

const OTHER_FAILURE = {
  title: 'Ошибка модели или инструмента',
  hint: 'Причина в подробностях. Исправьте её и продолжите запуск.',
};

/** A failure code in words and what to do about it. */
export function failureWords(reason: string): { title: string; hint: string } {
  return { ...(FAILURES[reason] ?? OTHER_FAILURE) };
}

/** A failure of a visit of a node. */
export interface RunFailure {
  nodeId: string;
  visit: number;
  reason: string;
  message: string;
  /** The failure the node is stopped by now, not one a resume has passed. */
  current: boolean;
}

/**
 * Every failure of a run, the newest first: those the feed keeps and, for a run older than
 * failures in the feed, the one in the state of a failed node.
 */
export function runFailures(
  run: Pick<WorkflowRun, 'nodes'>,
  events: readonly WorkflowRunEvent[],
): RunFailure[] {
  const failures: RunFailure[] = events.flatMap((event) =>
    event.kind === 'failure' && event.failure !== undefined
      ? [{ nodeId: event.nodeId, visit: event.visit, ...event.failure, current: false }]
      : [],
  );
  for (const [nodeId, state] of Object.entries(run.nodes)) {
    if (state.status !== 'failed' || state.failure === undefined) {
      continue;
    }
    const kept = failures.find((item) => item.nodeId === nodeId && item.visit === state.visits);
    if (kept === undefined) {
      failures.push({ nodeId, visit: state.visits, ...state.failure, current: true });
    } else {
      kept.current = true;
    }
  }
  return failures.reverse();
}

/** The node that sent a failed node back last, with the outcome and the start of its answer. */
export interface FailureLoop {
  node: string;
  outcome: string;
  answer: string;
}

export interface FailureExplanation {
  title: string;
  hint: string;
  /** How many times the node ran and its limit, for `visit_limit`. */
  visits?: { done: number; limit: number };
  loop?: FailureLoop;
}

/**
 * Explains the failure of a node: the reason in words, what to do and, when the node ran out of
 * visits, which node kept sending it back.
 */
export function failureExplanation(
  run: Pick<WorkflowRun, 'definition' | 'nodes'>,
  nodeId: string,
): FailureExplanation | null {
  const failure = run.nodes[nodeId]?.failure;
  if (failure === undefined) {
    return null;
  }
  const words = failureWords(failure.reason);
  if (failure.reason !== 'visit_limit') {
    return words;
  }
  const limit = run.definition.nodes[nodeId]?.maxVisits ?? DEFAULT_MAX_VISITS;
  const explanation: FailureExplanation = {
    ...words,
    visits: { done: run.nodes[nodeId]?.visits ?? limit, limit },
  };
  for (const [id, node] of Object.entries(run.definition.nodes)) {
    const state = run.nodes[id];
    const outcome = state?.outcome;
    if (id !== nodeId && outcome !== undefined && node.outcomes?.[outcome]?.includes(nodeId)) {
      const answer = (state?.answer ?? '').trim();
      explanation.loop = {
        node: id,
        outcome,
        answer: answer.length > 400 ? `${answer.slice(0, 400)}…` : answer,
      };
      break;
    }
  }
  return explanation;
}

export function runStatusText(status: WorkflowRunStatus): string {
  return RUN_STATUS[status];
}

/** A stopped run that `workflow.run.resume` continues. */
export function resumable(status: WorkflowRunStatus): boolean {
  return status === 'failed' || status === 'cancelled' || status === 'interrupted';
}

export type NodeTone = 'ok' | 'run' | 'bad' | 'muted';

/** Status of a node as text and tone; a node not entered yet has no state. */
export function nodeStatus(state: WorkflowNodeState | undefined): { text: string; tone: NodeTone } {
  switch (state?.status) {
    case undefined:
      return { text: 'ожидает', tone: 'muted' };
    case 'running':
      return { text: 'выполняется', tone: 'run' };
    case 'waiting':
      return { text: 'ждёт вас', tone: 'run' };
    case 'completed':
      return { text: 'готово', tone: 'ok' };
    case 'failed':
      return { text: 'ошибка', tone: 'bad' };
    case 'cancelled':
      return { text: 'отменён', tone: 'muted' };
  }
}

/** Workflows the sidebar lists before «Ещё N». */
export const SIDEBAR_WORKFLOWS = 6;

export interface SidebarWorkflow<R> {
  workflow: WorkflowSummary;
  /** Working runs of this workflow in the context folder. */
  runs: R[];
}

/**
 * The sidebar's list: workflows with working runs first, each with its runs, then the others in
 * the order of `workflow.list`. Runs of other folders or of workflows left out stay in `others`.
 */
export function sidebarWorkflows<R extends { cwd: string; workflowName: string }>(
  workflows: WorkflowSummary[],
  live: R[],
  folder: string | null,
  limit = SIDEBAR_WORKFLOWS,
): { shown: SidebarWorkflow<R>[]; hidden: number; others: R[] } {
  const claimed = new Set<R>();
  const rows = workflows.map((workflow) => {
    const runs = live.filter(
      (run) => !claimed.has(run) && run.cwd === folder && run.workflowName === workflow.name,
    );
    runs.forEach((run) => claimed.add(run));
    return { workflow, runs };
  });
  const sorted = [
    ...rows.filter((row) => row.runs.length > 0),
    ...rows.filter((row) => row.runs.length === 0),
  ];
  const shown = sorted.slice(0, limit);
  const listed = new Set(shown.flatMap((row) => row.runs));
  return {
    shown,
    hidden: sorted.length - shown.length,
    others: live.filter((run) => !listed.has(run)),
  };
}
