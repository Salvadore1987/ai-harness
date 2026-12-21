import type {
  WorkflowDefinition,
  WorkflowNodeState,
  WorkflowRun,
  WorkflowRunEvent,
  WorkflowRunStatus,
} from '@shared/protocol';
import { appendText, appendToolCall, applyToolResult, type AssistantBlock } from './chat';
import { changesFiles } from './tools';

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
  /** Nodes that may change files or run commands, with those tools. */
  writers: { node: string; tools: string[] }[];
}

/** What the user must see before a run: where the data goes and who changes the files. */
export function launchSummary(definition: WorkflowDefinition): LaunchSummary {
  const providers = new Map<string, string[]>();
  const writers: LaunchSummary['writers'] = [];
  for (const [id, node] of Object.entries(definition.nodes)) {
    if (node.type !== 'agent') {
      continue;
    }
    const provider = node.provider ?? 'провайдер по умолчанию';
    providers.set(provider, [...(providers.get(provider) ?? []), id]);
    const tools = (node.tools ?? []).filter((tool) => changesFiles(tool));
    if (tools.length > 0) {
      writers.push({ node: id, tools });
    }
  }
  return { providers: [...providers].map(([provider, nodes]) => ({ provider, nodes })), writers };
}

/** What a node did, in the blocks of the chat feed; stored texts and live fragments both fit. */
export function nodeFeed(events: readonly WorkflowRunEvent[], nodeId: string): AssistantBlock[] {
  let blocks: AssistantBlock[] = [];
  for (const event of events) {
    if (event.nodeId !== nodeId) {
      continue;
    }
    if (event.kind === 'thinking' || event.kind === 'content') {
      blocks = appendText(
        blocks,
        event.kind === 'thinking' ? 'thinking' : 'text',
        event.text ?? '',
      );
    } else if (event.kind === 'toolCall' && event.toolCall !== undefined) {
      blocks = appendToolCall(blocks, event.toolCall);
    } else if (event.kind === 'toolResult' && event.toolResult !== undefined) {
      const result = event.toolResult;
      blocks = applyToolResult(blocks, result.callId, result.name, {
        ok: result.ok,
        output: result.output,
        truncated: result.truncated,
        durationMs: result.durationMs,
        diff: result.diff ?? null,
      });
    }
  }
  return blocks;
}

const RUN_STATUS: Record<WorkflowRunStatus, string> = {
  running: 'выполняется',
  waiting: 'ждёт вашего решения',
  completed: 'готово',
  failed: 'остановлен из-за ошибки',
  cancelled: 'отменён',
  interrupted: 'прерван',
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
 * Where a run is: the nodes it works on now and the share of nodes done. A node sent back for
 * rework counts as not done again, so the share may go down; a completed run is 100%.
 */
export function runProgress(run: Pick<WorkflowRun, 'status' | 'active' | 'nodes' | 'definition'>): {
  stages: string[];
  percent: number;
} {
  const ids = Object.keys(run.definition.nodes);
  const done = ids.filter((id) => run.nodes[id]?.status === 'completed').length;
  return {
    stages: run.active.filter((id) => run.definition.nodes[id] !== undefined),
    percent:
      run.status === 'completed' || ids.length === 0 ? 100 : Math.round((done * 100) / ids.length),
  };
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
