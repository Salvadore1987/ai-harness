import '@xyflow/react/dist/base.css';
import {
  Background,
  BackgroundVariant,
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
import { formatDuration } from '../../lib/tools';
import {
  END,
  NODE_HEIGHT,
  NODE_WIDTH,
  graphEdges,
  graphNodes,
  layout,
  nodeStatus,
  nodeWrites,
  type FolderAgents,
  type Point,
} from '../../lib/workflows';

interface StepData extends Record<string, unknown> {
  id: string;
  kind: 'agent' | 'decision' | 'join' | 'end';
  /** Model of an agent, the kind of the other nodes. */
  caption: string;
  /** Whether the graph shows a run. */
  run: boolean;
  /** Run: the state of the node, absent before it starts. */
  state: WorkflowNodeState | undefined;
  /** Editor: outcomes to link from, and the problems of the node. */
  outcomes: string[] | null;
  problems: number;
  /** Editor: a node that may change files or run commands. */
  writes: boolean;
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

const FRAME = {
  ok: 'border-ok',
  run: 'border-accent bg-[#2d261c]',
  bad: 'border-danger bg-[#30211d]',
  muted: 'border-[#4a4a4a]',
};

const NOTE = { ok: 'text-ok', run: 'text-accent', bad: 'text-danger', muted: 'text-muted' };

/** Width of the pill of `join` and `end`; it is centred in the column of the other nodes. */
const PILL = { join: 130, end: 90 };

/** `готово · 6,3 с`: how long a finished agent took, or that the decision was yours. */
function timed(state: WorkflowNodeState | undefined, kind: StepData['kind'], text: string): string {
  if (state?.status !== 'completed') {
    return text;
  }
  if (kind === 'decision') {
    return `${text} · вы`;
  }
  return state.durationMs === undefined ? text : `${text} · ${formatDuration(state.durationMs)}`;
}

/** A node: a button that shows its feed or form; the status is written, not only coloured. */
function Step({ data }: NodeProps<StepNode>) {
  const editing = data.outcomes !== null;
  const status = nodeStatus(data.state);
  const pill = data.kind === 'join' || data.kind === 'end';
  const label = data.kind === 'end' ? 'Конец' : data.id;
  let note = '';
  let tone: keyof typeof FRAME = 'muted';
  if (editing) {
    if (data.problems > 0) {
      note = `проблем: ${String(data.problems)}`;
      tone = 'bad';
    } else if (data.writes) {
      note = 'меняет файлы';
    }
  } else {
    note = status.text;
    tone = data.state === undefined ? 'muted' : status.tone;
  }
  const noteTone = editing && data.problems === 0 ? 'run' : tone;
  // A node a run has not reached yet is dashed, as in the mockup.
  const waiting = data.run && data.state === undefined;
  const width = pill ? PILL[data.kind as 'join' | 'end'] : NODE_WIDTH;
  const side = (NODE_WIDTH - width) / 2;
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
        style={{
          width,
          height: pill ? 32 : NODE_HEIGHT,
          marginLeft: side,
          marginRight: side,
        }}
        // React Flow takes the mouse away from the nodes of a read-only graph.
        className={`pointer-events-auto flex flex-col border bg-raised text-left ${FRAME[tone]} ${
          waiting ? 'border-dashed text-muted' : 'text-fg'
        } ${pill ? 'items-center justify-center rounded-full text-[13px]' : 'justify-center rounded-[10px] px-3'} ${
          data.selected ? 'ring-2 ring-fg' : ''
        }`}
      >
        {pill ? (
          data.kind === 'end' ? (
            'Конец'
          ) : (
            `join: ${data.id}`
          )
        ) : (
          <>
            <span className="flex items-baseline gap-2 font-semibold">
              {label}
              {/* A new element per status: Chromium could keep painting the old text on the canvas. */}
              <small
                key={note}
                className={`ml-auto text-xs font-normal whitespace-nowrap ${NOTE[noteTone]}`}
              >
                {editing ? note : timed(data.state, data.kind, note)}
              </small>
            </span>
            <span className="truncate font-mono text-xs text-muted">{data.caption}</span>
          </>
        )}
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
  /** Agents the nodes may name. */
  agents: FolderAgents;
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
        caption:
          kind !== 'agent'
            ? KIND[kind]
            : node?.agent !== undefined
              ? `агент ${node.agent}`
              : node?.model || 'модель не выбрана',
        run: states !== undefined,
        state: states?.[id],
        outcomes:
          editing === undefined || node === undefined ? null : Object.keys(node.outcomes ?? {}),
        problems: editing?.problems.filter((problem) => problem.node === id).length ?? 0,
        writes: editing !== undefined && node !== undefined && nodeWrites(node, editing.agents),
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
      fitViewOptions={{ maxZoom: 1.25 }}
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
    >
      <Background variant={BackgroundVariant.Dots} gap={20} size={1} color="#333" />
    </ReactFlow>
  );
}
