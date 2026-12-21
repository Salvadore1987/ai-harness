import { ArrowLeft } from 'lucide-react';
import { useState } from 'react';
import type { WorkflowRun } from '@shared/protocol';
import { nodeFeed, nodeStatus, resumable, runStatusText } from '../../lib/workflows';
import { formatDuration } from '../../lib/tools';
import { useWorkflows, workflows } from '../../store';
import { Markdown } from '../chat/Markdown';
import { ThinkingBlock } from '../chat/ThinkingBlock';
import { ToolCard } from '../chat/ToolCard';
import { WorkflowGraph } from './WorkflowGraph';

const button = 'h-8 rounded-[9px] border border-[#3a3a3a] px-3 hover:bg-active disabled:opacity-40';
const mainButton =
  'h-8 rounded-[9px] bg-accent px-3 font-semibold text-surface hover:bg-[#ebb574] disabled:opacity-40';

/** A run: the graph with node states and the panel of the selected node. */
export function RunView({ run }: { run: WorkflowRun }) {
  const selected = useWorkflows((state) => state.selected);
  const busy = useWorkflows((state) => state.busy);
  const actions = workflows.getState();
  const stopped = run.status !== 'running' && run.status !== 'waiting';

  return (
    <>
      <header className="app-drag flex h-12 flex-none items-center gap-3 border-b border-border px-4">
        <button
          type="button"
          aria-label="Назад к списку"
          onClick={() => actions.closeRun()}
          className="grid size-8 place-items-center rounded-lg text-muted hover:bg-active hover:text-fg"
        >
          <ArrowLeft size={16} aria-hidden="true" />
        </button>
        <h1 className="truncate font-semibold">{run.input}</h1>
        <span className="text-xs text-muted">{run.workflowName}</span>
        <span role="status" className="text-[13px] text-accent">
          {runStatusText(run.status)}
        </span>
        <span className="flex-1" />
        {resumable(run.status) && (
          <button
            type="button"
            disabled={busy}
            onClick={() => void actions.resume()}
            className={mainButton}
          >
            Продолжить
          </button>
        )}
        {!stopped && (
          <button
            type="button"
            disabled={busy}
            onClick={() => void actions.cancel()}
            className={button}
          >
            Отменить
          </button>
        )}
        {stopped && (
          <button
            type="button"
            disabled={busy}
            onClick={() => actions.requestDeleteRun(run)}
            className={button}
          >
            Удалить
          </button>
        )}
      </header>
      <div className="flex min-h-0 flex-1">
        <div className="min-w-0 flex-1">
          <WorkflowGraph
            definition={run.definition}
            states={run.nodes}
            selected={selected}
            onSelect={(id) => actions.select(id)}
            label="Граф запуска"
          />
        </div>
        <section
          aria-label="Узел"
          className="thin-scroll w-[360px] flex-none overflow-y-auto border-l border-border p-4"
        >
          {run.status === 'completed' && run.result !== undefined && (
            <div className="mb-4 rounded-[10px] border border-ok/40 p-3">
              <h2 className="mb-1 text-[13px] font-semibold text-ok">Результат</h2>
              <Markdown text={run.result} live={false} />
            </div>
          )}
          {selected !== null && <NodePanel run={run} nodeId={selected} />}
        </section>
      </div>
    </>
  );
}

function NodePanel({ run, nodeId }: { run: WorkflowRun; nodeId: string }) {
  const events = useWorkflows((state) => state.events);
  const node = run.definition.nodes[nodeId];
  const state = run.nodes[nodeId];
  const status = nodeStatus(state);
  if (node === undefined) {
    return <p className="text-muted">Ответ последнего узла становится результатом запуска.</p>;
  }
  const live = state?.status === 'running';
  const blocks = nodeFeed(events, nodeId);

  return (
    <div className="flex flex-col gap-2">
      <h2 className="font-semibold">
        {nodeId} <span className="font-normal text-subtle">{status.text}</span>
      </h2>
      {node.type === 'agent' && (
        <p className="font-mono text-xs text-muted">
          {[node.provider, node.model].filter(Boolean).join(' / ')}
        </p>
      )}
      {state === undefined && <p className="text-muted">Узел ещё не запускался.</p>}
      {state?.failure !== undefined && (
        <div role="alert" className="rounded-[10px] border border-danger/40 bg-danger/10 p-3">
          {state.failure.message}
          <p className="mt-1 text-[13px] text-muted">
            Продолжение запустит заново только незавершённые узлы; готовые ответы сохранены.
          </p>
        </div>
      )}
      {state?.status === 'waiting' && <Decision run={run} nodeId={nodeId} />}
      {node.type === 'decision' && state?.status === 'completed' && (
        <p className="text-[13px]">
          Вы выбрали <b>{state.outcome}</b>
          {state.answer === undefined || state.answer === '' ? '' : `: ${state.answer}`}
        </p>
      )}
      {blocks.map((block, index) => {
        const last = index === blocks.length - 1;
        if (block.type === 'thinking') {
          return (
            <ThinkingBlock
              key={`${String(index)}-${live ? 'live' : 'done'}`}
              text={block.text}
              live={live}
              active={live && last}
            />
          );
        }
        if (block.type === 'tool') {
          return <ToolCard key={block.callId === '' ? index : block.callId} block={block} />;
        }
        if (block.type === 'text') {
          return <Markdown key={index} text={block.text} live={live && last} />;
        }
        return null;
      })}
      {state?.promptTokens !== undefined && (
        <p className="text-xs text-muted">
          {state.promptTokens} токенов на входе, {state.completionTokens ?? 0} на выходе
          {state.durationMs === undefined ? '' : ` · ${formatDuration(state.durationMs)}`}
        </p>
      )}
    </div>
  );
}

/** Question of a decision node, its outcomes and an optional comment for the next nodes. */
function Decision({ run, nodeId }: { run: WorkflowRun; nodeId: string }) {
  const [comment, setComment] = useState('');
  const busy = useWorkflows((state) => state.busy);
  const outcomes = Object.entries(run.definition.nodes[nodeId]?.outcomes ?? {});
  const question = run.nodes[nodeId]?.question ?? '';

  return (
    <div className="flex flex-col gap-2">
      <div className="rounded-[10px] border border-border-strong p-3">
        <Markdown text={question} live={false} />
      </div>
      <label className="flex flex-col gap-1.5 text-[13px] text-subtle">
        Комментарий (необязательно)
        <textarea
          rows={3}
          value={comment}
          onChange={(event) => setComment(event.target.value)}
          className="rounded-[9px] border border-border-strong bg-surface p-2 text-sm text-fg"
        />
      </label>
      <div className="flex flex-wrap gap-2">
        {outcomes.map(([outcome], index) => (
          <button
            key={outcome}
            type="button"
            disabled={busy}
            onClick={() => void workflows.getState().decide(nodeId, outcome, comment)}
            className={index === 0 ? mainButton : button}
          >
            {outcome}
          </button>
        ))}
      </div>
      <p className="text-xs text-muted">
        {outcomes.map(([outcome, targets]) => `${outcome} → ${targets.join(', ')}`).join('; ')}
      </p>
    </div>
  );
}
