import '@xyflow/react/dist/base.css';
import {
  BaseEdge,
  Handle,
  Position,
  ReactFlow,
  type Edge,
  type EdgeProps,
  type Node,
  type NodeChangeset,
  type NodeProps,
} from '@xyflow/react';
import { useMemo } from 'react';
import type { WorkflowDefinition, WorkflowNodeState, WorkflowProblem } from '@shared/protocol';
import {
  END,
  NODE_HEIGHT,
  NODE_WIDTH,
  graphEdges,
  graphNodes,
  layout,
  nodeStatus,
  type Point,
} from '../../lib/workflows';

interface StepData extends Record<string, unknown> {
  id: string;
  kind: 'agent' | 'decision' | 'join' | 'end';
  /** Model of an agent, the kind of the other nodes. */
  caption: string;
  /** Run: the state of the node, absent before it starts. */
  state: WorkflowNodeState | undefined;
  /** Editor: outcomes to link from, and the problems of the node. */
  outcomes: string[] | null;
  problems: number;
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

/** A node: a button that shows its feed or form; the status is written, not only coloured. */
function Step({ data }: NodeProps<StepNode>) {
  const editing = data.outcomes !== null;
  const status = nodeStatus(data.state);
  const label = data.kind === 'end' ? 'Конец' : data.id;
  const note = editing
    ? data.problems > 0
      ? `проблем: ${String(data.problems)}`
      : ''
    : status.text;
  const tone = editing
    ? data.problems > 0
      ? 'bad'
      : 'muted'
    : data.state === undefined
      ? 'muted'
      : status.tone;
  return (
    <>
      <Handle
        type="target"
        position={Position.Top}
        className={editing ? '!size-2.5 !bg-border-strong' : '!opacity-0'}
        isConnectable={editing}
      />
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
        aria-label={note === '' ? label : `${label}: ${note}`}
        onClick={() => data.onSelect(data.id)}
        style={{ width: NODE_WIDTH, height: NODE_HEIGHT }}
        className={`flex flex-col justify-center rounded-[10px] border bg-raised px-3 text-left ${TONE[tone]} ${
          data.selected ? 'ring-2 ring-accent/70' : ''
        }`}
      >
        <span className="flex items-baseline gap-2 font-semibold text-fg">
          {label}
          {data.kind !== 'end' && (
            // A new element per status: Chromium could keep painting the old text on the canvas.
            <small key={note} className="font-normal">
              {note}
            </small>
          )}
        </span>
        <span className="truncate font-mono text-xs text-muted">{data.caption}</span>
      </button>
      {data.outcomes === null ? (
        <Handle
          type="source"
          position={Position.Bottom}
          className="!opacity-0"
          isConnectable={false}
        />
      ) : (
        data.outcomes.map((outcome, index, all) => {
          const left = `${String(((index + 1) / (all.length + 1)) * 100)}%`;
          return (
            <Handle
              key={outcome}
              id={outcome}
              type="source"
              position={Position.Bottom}
              title={`Исход ${outcome}: протяните к узлу`}
              style={{ left }}
              className="!size-2.5 !bg-accent"
            >
              {all.length > 1 && (
                <span className="pointer-events-none absolute left-1/2 top-2.5 -translate-x-1/2 whitespace-nowrap text-[10px] text-subtle">
                  {outcome}
                </span>
              )}
            </Handle>
          );
        })
      )}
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

/** What the editor does with the canvas; the same changes are made in the node form. */
export interface GraphEditing {
  problems: readonly WorkflowProblem[];
  onMove: (id: string, position: Point) => void;
  onConnect: (source: string, outcome: string, target: string) => void;
  onDisconnect: (source: string, outcome: string, target: string) => void;
}

interface WorkflowGraphProps {
  definition: WorkflowDefinition;
  /** Run: the state of each node. */
  states?: Record<string, WorkflowNodeState>;
  /** Editor: nodes move and link; without it the graph is read-only. */
  editing?: GraphEditing;
  selected: string | null;
  onSelect: (id: string) => void;
  label: string;
}

/** A workflow on a canvas: read-only with the states of a run, or open to editing. */
export function WorkflowGraph({
  definition,
  states,
  editing,
  selected,
  onSelect,
  label,
}: WorkflowGraphProps) {
  const points = useMemo(() => layout(definition), [definition]);
  const edges = useMemo<Edge[]>(
    () =>
      graphEdges(definition).map((edge) => ({
        id: edge.id,
        source: edge.source,
        target: edge.target,
        sourceHandle: editing === undefined ? null : edge.outcome,
        ...(edge.back ? { type: 'back', targetHandle: 'back' } : {}),
        // The editor names outcomes at their handles instead.
        ...(edge.label === null || editing !== undefined ? {} : { label: edge.label }),
        data: { outcome: edge.outcome },
        deletable: editing !== undefined,
        style: { stroke: edge.back ? '#b98a50' : '#777', strokeWidth: 1.5 },
        markerEnd: { type: 'arrowclosed' as const, color: edge.back ? '#b98a50' : '#9a9a9a' },
        labelStyle: { fill: '#d4d4d4', fontSize: 12 },
        labelBgStyle: { fill: '#1f1f1f' },
      })),
    [definition, editing],
  );
  const ids = graphNodes(definition);
  // The editor always shows `end`, so an outcome can be led there.
  const canvas = editing !== undefined && !ids.includes(END) ? [...ids, END] : ids;
  const nodes: StepNode[] = canvas.map((id) => {
    const node = definition.nodes[id];
    const kind = node?.type ?? 'end';
    return {
      id,
      type: 'step',
      position: points[id] ?? { x: 0, y: 0 },
      focusable: false,
      draggable: editing !== undefined && node !== undefined,
      deletable: false,
      data: {
        id,
        kind,
        caption: kind === 'agent' ? node?.model || 'модель не выбрана' : KIND[kind],
        state: states?.[id],
        outcomes:
          editing === undefined || node === undefined ? null : Object.keys(node.outcomes ?? {}),
        problems: editing?.problems.filter((problem) => problem.node === id).length ?? 0,
        selected: id === selected,
        onSelect,
      },
    };
  });

  function changeNodes(changes: NodeChangeset<StepNode>): void {
    for (const change of changes.getByType('position')) {
      if (change.position !== undefined) {
        editing?.onMove(change.id, {
          x: Math.round(change.position.x),
          y: Math.round(change.position.y),
        });
      }
    }
  }

  return (
    <ReactFlow
      nodes={nodes}
      edges={edges}
      nodeTypes={NODE_TYPES}
      edgeTypes={EDGE_TYPES}
      fitView
      nodesDraggable={editing !== undefined}
      nodesConnectable={editing !== undefined}
      elementsSelectable={editing !== undefined}
      edgesFocusable={false}
      deleteKeyCode={editing === undefined ? null : ['Backspace', 'Delete']}
      onNodesChange={changeNodes}
      onConnect={({ source, sourceHandle, target }) => {
        if (sourceHandle !== null) {
          editing?.onConnect(source, sourceHandle, target);
        }
      }}
      onEdgesDelete={(deleted) => {
        for (const edge of deleted) {
          const outcome = (edge.data as { outcome?: string } | undefined)?.outcome;
          if (outcome !== undefined) {
            editing?.onDisconnect(edge.source, outcome, edge.target);
          }
        }
      }}
      proOptions={{ hideAttribution: true }}
      aria-label={label}
    />
  );
}
