import '@xyflow/react/dist/base.css';
import {
  BaseEdge,
  Handle,
  Position,
  ReactFlow,
  type Edge,
  type EdgeProps,
  type Node,
  type NodeProps,
} from '@xyflow/react';
import { useMemo } from 'react';
import type { WorkflowNodeState, WorkflowRun } from '@shared/protocol';
import {
  NODE_HEIGHT,
  NODE_WIDTH,
  graphEdges,
  graphNodes,
  layout,
  nodeStatus,
} from '../../lib/workflows';

interface StepData extends Record<string, unknown> {
  id: string;
  kind: 'agent' | 'decision' | 'join' | 'end';
  /** Model of an agent, the kind of the other nodes. */
  caption: string;
  state: WorkflowNodeState | undefined;
  selected: boolean;
  onSelect: (id: string) => void;
}

type StepNode = Node<StepData, 'step'>;

const KIND: Record<StepData['kind'], string> = {
  agent: 'Агент',
  decision: 'Решение человека',
  join: 'Ждёт все ветки',
  end: 'Конец',
};

const TONE = {
  ok: 'border-ok/60 text-ok',
  run: 'border-accent text-accent',
  bad: 'border-danger text-danger',
  muted: 'border-border-strong text-muted',
};

/** A node: a button that shows its feed; the status is written, not only coloured. */
function Step({ data }: NodeProps<StepNode>) {
  const status = nodeStatus(data.state);
  const label = data.kind === 'end' ? 'Конец' : data.id;
  return (
    <>
      <Handle type="target" position={Position.Top} className="!opacity-0" isConnectable={false} />
      <Handle
        id="back"
        type="target"
        position={Position.Right}
        className="!opacity-0"
        isConnectable={false}
      />
      <button
        type="button"
        aria-pressed={data.selected}
        aria-label={`${label}: ${status.text}`}
        onClick={() => data.onSelect(data.id)}
        style={{ width: NODE_WIDTH, height: NODE_HEIGHT }}
        className={`flex flex-col justify-center rounded-[10px] border bg-raised px-3 text-left ${
          TONE[data.state === undefined ? 'muted' : status.tone]
        } ${data.selected ? 'ring-2 ring-accent/70' : ''}`}
      >
        <span className="flex items-baseline gap-2 font-semibold text-fg">
          {label}
          {data.kind !== 'end' && <small className="font-normal">{status.text}</small>}
        </span>
        <span className="truncate font-mono text-xs text-muted">{data.caption}</span>
      </button>
      <Handle
        type="source"
        position={Position.Bottom}
        className="!opacity-0"
        isConnectable={false}
      />
    </>
  );
}

/** A line back to an earlier node: around the right side, so it crosses no node. */
function BackEdge({ sourceX, sourceY, targetX, targetY, label, markerEnd, style }: EdgeProps) {
  const right = Math.max(sourceX + NODE_WIDTH / 2, targetX) + 30;
  const below = sourceY + 16;
  const path = `M${sourceX},${sourceY} L${sourceX},${below} L${right},${below} L${right},${targetY} L${targetX},${targetY}`;
  return (
    <>
      <BaseEdge path={path} {...(markerEnd === undefined ? {} : { markerEnd })} style={style} />
      {label !== undefined && (
        <text x={right + 8} y={below + 14} fill="#d4d4d4" fontSize={12}>
          {label}
        </text>
      )}
    </>
  );
}

const NODE_TYPES = { step: Step };
const EDGE_TYPES = { back: BackEdge };

interface WorkflowGraphProps {
  run: WorkflowRun;
  selected: string | null;
  onSelect: (id: string) => void;
}

/** The run's workflow, read-only, with the state of each node. */
export function WorkflowGraph({ run, selected, onSelect }: WorkflowGraphProps) {
  const definition = run.definition;
  const points = useMemo(() => layout(definition), [definition]);
  const edges = useMemo<Edge[]>(
    () =>
      graphEdges(definition).map((edge) => ({
        id: edge.id,
        source: edge.source,
        target: edge.target,
        ...(edge.back ? { type: 'back', targetHandle: 'back' } : {}),
        ...(edge.label === null ? {} : { label: edge.label }),
        style: { stroke: edge.back ? '#b98a50' : '#777', strokeWidth: 1.5 },
        markerEnd: { type: 'arrowclosed' as const, color: edge.back ? '#b98a50' : '#9a9a9a' },
        labelStyle: { fill: '#d4d4d4', fontSize: 12 },
        labelBgStyle: { fill: '#1f1f1f' },
      })),
    [definition],
  );
  const nodes: StepNode[] = graphNodes(definition).map((id) => {
    const node = definition.nodes[id];
    const kind = node?.type ?? 'end';
    return {
      id,
      type: 'step',
      position: points[id] ?? { x: 0, y: 0 },
      focusable: false,
      data: {
        id,
        kind,
        caption: kind === 'agent' ? (node?.model ?? '') : KIND[kind],
        state: run.nodes[id],
        selected: id === selected,
        onSelect,
      },
    };
  });

  return (
    <ReactFlow
      nodes={nodes}
      edges={edges}
      nodeTypes={NODE_TYPES}
      edgeTypes={EDGE_TYPES}
      fitView
      nodesDraggable={false}
      nodesConnectable={false}
      elementsSelectable={false}
      edgesFocusable={false}
      proOptions={{ hideAttribution: true }}
      aria-label="Граф запуска"
    />
  );
}
