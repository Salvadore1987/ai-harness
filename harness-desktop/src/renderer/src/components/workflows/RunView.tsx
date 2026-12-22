import { useState } from 'react';
import type { WorkflowRun } from '@shared/protocol';
import {
  RUN_TONE,
  failedNode,
  failureExplanation,
  nodeFeed,
  nodeStatus,
  resumable,
  runProgress,
  runStatusText,
  times,
} from '../../lib/workflows';
import { formatDuration } from '../../lib/tools';
import { useWorkflows, workflows } from '../../store';
import { Markdown } from '../chat/Markdown';
import { ThinkingBlock } from '../chat/ThinkingBlock';
import { ToolCard } from '../chat/ToolCard';
import { WorkflowGraph } from './WorkflowGraph';

const button =
  'h-8 rounded-lg border border-border-strong bg-raised px-3 hover:bg-active disabled:opacity-40';
const mainButton =
  'h-8 rounded-lg bg-accent px-3 font-semibold text-surface hover:bg-[#f0b56c] disabled:opacity-40';
const TONE = { ok: 'text-ok', run: 'text-accent', bad: 'text-danger', muted: 'text-muted' };
const tokens = new Intl.NumberFormat('ru-RU');

/** A run: the graph with node states and the panel of the selected node. */
export function RunView({ run }: { run: WorkflowRun }) {
  const selected = useWorkflows((state) => state.selected);
  const busy = useWorkflows((state) => state.busy);
  const actions = workflows.getState();
  const stopped = run.status !== 'running' && run.status !== 'waiting';
  const { stages, percent } = runProgress(run);
  const failed = failedNode(run);
  const failure = failed === undefined ? null : failureExplanation(run, failed);

  return (
    <>
      <header className="app-drag flex h-12 flex-none items-center gap-3 border-b border-border px-4">
        <button type="button" onClick={() => actions.closeRun()} className={button}>
          Назад
        </button>
        <h1 className="truncate font-semibold" title={`Задача: ${run.input}`}>
          {run.workflowName}
        </h1>
        <span role="status" className={`text-[13px] ${RUN_TONE[run.status]}`}>
          {runStatusText(run.status)}
        </span>
        {failed !== undefined && (
          <button
            type="button"
            onClick={() => actions.select(failed)}
            className="truncate text-[13px] text-danger hover:underline"
          >
            {failed}: {failure?.title ?? 'ошибка'}
          </button>
        )}
        {stages.length > 0 && (
          <span className="truncate text-[13px]">
            <span className="text-muted">Этап: </span>
            <span className="font-mono">{stages.join(', ')}</span>
          </span>
        )}
        <div
          role="progressbar"
          aria-label="Выполнено"
          aria-valuenow={percent}
          aria-valuemin={0}
          aria-valuemax={100}
          className="flex flex-none items-center gap-2 text-xs text-muted"
        >
          <span className="h-1.5 w-24 overflow-hidden rounded-full bg-active">
            <span
              className="block h-full rounded-full bg-accent"
              style={{ width: `${String(percent)}%` }}
            />
          </span>
          {percent}%
        </div>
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
          className="thin-scroll w-[370px] flex-none overflow-y-auto border-l border-border px-4 py-3.5"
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
        {nodeId} <span className={`font-normal ${TONE[status.tone]}`}>{status.text}</span>
      </h2>
      {node.type === 'agent' && (
        <p className="font-mono text-xs text-muted">
          {[node.provider, node.model].filter(Boolean).join(' / ')}
        </p>
      )}
      {state === undefined && <p className="text-muted">Узел ещё не запускался.</p>}
      {state?.failure !== undefined && (
        <Failure run={run} nodeId={nodeId} message={state.failure.message} />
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
          {tokens.format(state.promptTokens)} токенов на входе,{' '}
          {tokens.format(state.completionTokens ?? 0)} на выходе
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
      <div className="rounded-[10px] border border-border bg-raised px-3 py-2">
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
        {outcomes.map(([outcome, targets]) => `${outcome} → ${targets.join(', ')}`).join(', ')}.
        Комментарий увидит следующий узел, если в его промпте есть {`{{${nodeId}}}`}.
      </p>
    </div>
  );
}

/** Why a node failed and what a resume repeats: only the unfinished nodes. */
function Failure({ run, nodeId, message }: { run: WorkflowRun; nodeId: string; message: string }) {
  const busy = useWorkflows((state) => state.busy);
  const explanation = failureExplanation(run, nodeId);
  const kept = Object.entries(run.nodes)
    .filter(([, state]) => state.status === 'completed')
    .map(([id]) => id);
  const loop = explanation?.loop;
  return (
    <>
      <div
        role="alert"
        className="flex flex-col gap-1.5 rounded-[10px] border border-border bg-raised px-3 py-2 text-[13px]"
      >
        <b className="text-danger">{explanation?.title ?? message}</b>
        {explanation?.visits !== undefined && (
          <p>
            {nodeId} выполнялся {times(explanation.visits.done)}, лимит maxVisits —{' '}
            {explanation.visits.limit}.
          </p>
        )}
        {loop !== undefined && (
          <>
            <p>
              Последним его вернул <b>{loop.node}</b> с исходом <b>{loop.outcome}</b>
              {loop.answer === '' ? '.' : ':'}
            </p>
            {loop.answer !== '' && (
              <blockquote className="border-l-2 border-border-strong pl-2 whitespace-pre-wrap text-muted">
                {loop.answer}
              </blockquote>
            )}
            <button
              type="button"
              onClick={() => workflows.getState().select(loop.node)}
              className="self-start text-accent hover:underline"
            >
              Открыть {loop.node}
            </button>
          </>
        )}
        {explanation !== null && <p className="text-muted">{explanation.hint}</p>}
        {explanation !== null && (
          <details className="text-xs text-muted">
            <summary className="cursor-pointer">Подробности</summary>
            {message}
          </details>
        )}
      </div>
      <p>
        Продолжение запустит заново только <b>{nodeId}</b>
        {kept.length === 0 ? '.' : `. Ответы ${kept.join(', ')} сохранены.`}
      </p>
      {resumable(run.status) && (
        <button
          type="button"
          disabled={busy}
          onClick={() => void workflows.getState().resume()}
          className={`${mainButton} self-start`}
        >
          Продолжить с {nodeId}
        </button>
      )}
    </>
  );
}
